package app.sdm.android

import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.ensureActive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

/** Pembungkus yt-dlp (untuk YouTube/TikTok/Instagram dsb.) + cadangan unduh langsung untuk file biasa. */
object Downloader {
    private var ready = false

    @Synchronized
    fun ensureInit(ctx: Context) {
        if (ready) return
        YoutubeDL.getInstance().init(ctx)
        FFmpeg.getInstance().init(ctx)
        ready = true
    }

    /** Perbarui yt-dlp (situs sering berubah; mesin lama = gagal). */
    fun update(ctx: Context): String {
        ensureInit(ctx)
        return try {
            val r = YoutubeDL.getInstance().updateYoutubeDL(ctx)
            "Mesin unduh: " + (r?.toString() ?: "sudah terbaru")
        } catch (e: Exception) {
            "Gagal memperbarui: " + (e.message ?: "").take(120)
        }
    }

    fun cancel(id: String) {
        try { YoutubeDL.getInstance().destroyProcessById(id) } catch (_: Exception) {}
    }

    class Result(val name: String, val uri: String)

    suspend fun run(ctx: Context, item: Item, onProgress: (Float, String) -> Unit): Result {
        ensureInit(ctx)
        val dir = File(ctx.cacheDir, "dl/${item.id}").apply { deleteRecursively(); mkdirs() }
        try {
            val file = try {
                viaYtDlp(item, dir, onProgress)
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                if (looksLikeFile(item.url) || (e.message ?: "").contains("Unsupported URL")) {
                    onProgress(0f, "Mengunduh langsung")
                    direct(item.url, dir, onProgress)
                } else throw e
            }
            val uri = saveToDownloads(ctx, file)
            return Result(file.name, uri)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun viaYtDlp(item: Item, dir: File, onProgress: (Float, String) -> Unit): File {
        val req = YoutubeDLRequest(item.url)
        req.addOption("-o", dir.absolutePath + "/%(title).120B [%(id)s].%(ext)s")
        req.addOption("--no-playlist")
        req.addOption("--no-mtime")
        if (item.mode == Mode.AUDIO) {
            req.addOption("-f", "ba/b")
            req.addOption("-x")
            req.addOption("--audio-format", "mp3")
            req.addOption("--audio-quality", "0")
        } else {
            req.addOption("-f", "bv*+ba/b")
            val h = Prefs.height
            req.addOption("-S", if (h > 0) "res:$h,ext:mp4:m4a" else "ext:mp4:m4a")
            req.addOption("--merge-output-format", "mp4")
        }
        YoutubeDL.getInstance().execute(req, item.id) { p, _, line ->
            onProgress(if (p < 0) 0f else p / 100f, line.take(80))
        }
        return biggest(dir) ?: error("Tidak ada file hasil unduhan")
    }

    private fun biggest(dir: File): File? =
        dir.listFiles { f -> f.isFile && !f.name.endsWith(".part") && !f.name.endsWith(".ytdl") && !f.name.endsWith(".temp") }
            ?.maxByOrNull { it.length() }

    private fun looksLikeFile(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return Regex("""\.[a-z0-9]{2,5}$""").containsMatchIn(path) && !path.endsWith(".html") && !path.endsWith(".php") && !path.endsWith(".htm")
    }

    private suspend fun direct(url: String, dir: File, onProgress: (Float, String) -> Unit): File {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
        c.instanceFollowRedirects = true
        if (c.responseCode !in 200..299) error("Server menjawab HTTP ${c.responseCode}")
        val type = c.contentType ?: ""
        if (type.startsWith("text/html")) error("Link ini halaman web, bukan file/video yang bisa diunduh")
        var name = Regex("""filename\*?=(?:UTF-8'')?"?([^";]+)""").find(c.getHeaderField("Content-Disposition") ?: "")?.groupValues?.get(1)
        if (name.isNullOrBlank()) name = java.net.URLDecoder.decode(url.substringBefore('?').substringAfterLast('/'), "UTF-8")
        if (name.isBlank()) name = "unduhan"
        name = name.replace(Regex("""[\\/:*?"<>|]"""), "_")
        val out = File(dir, name)
        val total = c.contentLengthLong
        var got = 0L
        c.inputStream.use { ins ->
            out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = ins.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    got += n
                    if (total > 0) onProgress(got.toFloat() / total, "${got / 1024 / 1024} MB")
                }
            }
        }
        return out
    }

    /** Simpan ke Download/SDM lewat MediaStore (tidak butuh izin penyimpanan di Android 10+). */
    private fun saveToDownloads(ctx: Context, f: File): String {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"
        val cr = ctx.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SDM")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("Tidak bisa membuat file di Download")
        try {
            cr.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
        v.clear()
        v.put(MediaStore.MediaColumns.IS_PENDING, 0)
        cr.update(uri, v, null, null)
        return uri.toString()
    }

    /** Ubah pesan galat yt-dlp yang panjang menjadi kalimat yang berguna. */
    fun friendly(msg: String?): String {
        val m = msg ?: ""
        val low = m.lowercase()
        val detail = m.lines().lastOrNull { it.isNotBlank() }?.take(140) ?: ""
        val head = when {
            "unsupported url" in low -> "Link ini bukan video/file yang bisa diunduh"
            "sign in" in low || "not a bot" in low || "login" in low -> "Situs meminta login/verifikasi (coba Perbarui mesin di Pengaturan)"
            "private" in low -> "Video bersifat pribadi"
            "unable to resolve" in low || "network" in low || "timed out" in low -> "Koneksi bermasalah"
            "requested format" in low -> "Format yang diminta tidak tersedia (coba Perbarui mesin)"
            "http error 403" in low || "http error 429" in low -> "Situs menolak permintaan (coba lagi nanti atau Perbarui mesin)"
            else -> "Gagal mengunduh"
        }
        return if (detail.isNotBlank()) "$head — $detail" else head
    }
}
