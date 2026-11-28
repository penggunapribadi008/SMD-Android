package app.sdm.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class Release(val tag: String, val version: String, val notes: String, val url: String, val size: Long)

sealed class UState {
    object Idle : UState()
    object Checking : UState()
    object Latest : UState()
    class Found(val r: Release) : UState()
    class Downloading(val r: Release, val done: Long, val total: Long) : UState()
    class Ready(val r: Release, val file: File) : UState()
    class Failed(val msg: String) : UState()
}

/**
 * Auto update dari GitHub: membaca rilis "latest" repo ini, membandingkan versi (v1.2.3),
 * mengunduh APK-nya, lalu membuka pemasang Android. Repo diisi otomatis saat build di GitHub Actions.
 */
object Updater {
    @Volatile var state: UState = UState.Idle
        private set
    @Volatile var hidden = false
        private set
    @Volatile private var cancel = false
    private var checking = false
    private var downloading = false

    private fun set(s: UState) {
        state = s
        if (s !is UState.Downloading) hidden = false
        Store.changed()
    }

    fun hide() { hidden = true; Store.changed() }
    fun dismiss() { set(UState.Idle) }
    fun cancelDownload() { cancel = true }

    fun current(ctx: Context): String =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    // ---- logika murni (diuji di JVM) ----
    fun parseVersion(v: String): List<Int>? {
        val core = v.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        if (parts.isEmpty() || parts.size > 4) return null
        val nums = ArrayList<Int>()
        for (p in parts) nums.add(p.toIntOrNull() ?: return null)
        return nums
    }

    fun newer(remote: String, local: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val l = parseVersion(local) ?: return false
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = if (i < r.size) r[i] else 0
            val b = if (i < l.size) l[i] else 0
            if (a != b) return a > b
        }
        return false
    }

    fun parseRelease(json: String): Release? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name", "")
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name", "").endsWith(".apk", true)) {
                return Release(tag, tag.removePrefix("v").removePrefix("V"), o.optString("body", ""), a.getString("browser_download_url"), a.optLong("size", 0L))
            }
        }
        return null
    }

    private fun friendly(e: Throwable): String = when (e) {
        is UnknownHostException -> "Tidak ada koneksi internet"
        is SocketTimeoutException -> "Koneksi timeout"
        is HttpException -> "Server menjawab HTTP " + e.code
        else -> e.message ?: e.javaClass.simpleName
    }

    /** Periksa rilis terbaru. manual=true menampilkan hasilnya (terbaru / gagal); otomatis diam kecuali ada pembaruan. */
    fun check(ctx: Context, manual: Boolean) {
        val app = ctx.applicationContext
        synchronized(this) { if (checking) return; checking = true }
        Thread {
            try {
                val repo = app.getString(R.string.update_repo)
                if (repo.isBlank()) {
                    if (manual) set(UState.Failed("Pembaruan belum aktif: aplikasi ini dibangun tanpa alamat repo GitHub (gunakan APK dari GitHub Actions)."))
                    return@Thread
                }
                if (manual) set(UState.Checking)
                val c = Http.open("https://api.github.com/repos/$repo/releases/latest", null)
                try {
                    val code = c.responseCode
                    if (code == 404) {   // belum ada rilis
                        if (manual) set(UState.Latest)
                        return@Thread
                    }
                    if (code >= 400) throw HttpException(code)
                    val body = c.inputStream.bufferedReader().use { it.readText() }
                    val r = parseRelease(body)
                    if (r != null && newer(r.version, current(app))) {
                        set(UState.Found(r))
                        if (Prefs.autoUpdate) download(app, r)
                    } else if (manual) {
                        set(UState.Latest)
                    }
                } finally {
                    c.disconnect()
                }
            } catch (e: Exception) {
                if (manual) set(UState.Failed(friendly(e)))
            } finally {
                synchronized(this) { checking = false }
            }
        }.start()
    }

    fun download(ctx: Context, r: Release) {
        val app = ctx.applicationContext
        synchronized(this) { if (downloading) return; downloading = true }
        cancel = false
        Thread {
            try {
                val dir = File(app.getExternalFilesDir(null) ?: app.filesDir, "updates")
                dir.mkdirs()
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, "SDM-" + r.version + ".apk")
                val tmp = File(dir, f.name + ".part")
                set(UState.Downloading(r, 0L, r.size))
                var last = 0L
                val ok = copy(r.url, tmp) { done ->
                    val now = System.currentTimeMillis()
                    if (now - last > 300) { last = now; set(UState.Downloading(r, done, r.size)) }
                }
                if (!ok || cancel) { tmp.delete(); set(UState.Idle); return@Thread }
                if (r.size > 0L && tmp.length() != r.size) throw IOException("Ukuran file tidak cocok (${tmp.length()} dari ${r.size})")
                if (!tmp.renameTo(f)) throw IOException("Gagal menyimpan pembaruan")
                set(UState.Ready(r, f))
                // otomatis membuka pemasang, kecuali ada unduhan yang sedang berjalan (pemasangan akan menghentikannya)
                if (Prefs.autoUpdate && Store.items.none { it.st == St.RUNNING || it.st == St.QUEUED }) {
                    Handler(Looper.getMainLooper()).post { install(app, f) }
                }
            } catch (e: Exception) {
                set(UState.Failed(friendly(e)))
            } finally {
                synchronized(this) { downloading = false }
            }
        }.start()
    }

    /** @return true bila pemasang dibuka; false bila izin "pasang aplikasi dari sumber ini" harus diberikan dulu. */
    fun install(ctx: Context, f: File): Boolean {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }

    /** @return false bila dibatalkan */
    fun copy(url: String, out: File, onProgress: (Long) -> Unit): Boolean {
        val c = Http.open(url, null)
        try {
            if (c.responseCode >= 400) throw HttpException(c.responseCode)
            c.inputStream.use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        if (cancel) return false
                        val n = ins.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        done += n
                        onProgress(done)
                    }
                }
            }
            return true
        } finally {
            try { c.disconnect() } catch (e: Exception) { }
        }
    }
}
