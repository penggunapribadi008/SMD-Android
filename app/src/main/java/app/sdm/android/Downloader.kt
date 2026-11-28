package app.sdm.android

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Pembungkus yt-dlp untuk situs video (YouTube, TikTok, Instagram, dll.). File biasa lewat Fetcher. */
object Downloader {
    private var ready = false

    @Synchronized
    fun ensureInit(ctx: Context) {
        if (ready) return
        try {
            YoutubeDL.getInstance().init(ctx)
            FFmpeg.getInstance().init(ctx)
        } catch (e: Exception) {
            throw IllegalStateException("Mesin video (yt-dlp) gagal dimulai: " + (e.message ?: e.javaClass.simpleName), e)
        }
        ready = true
    }

    /** Perbarui yt-dlp (situs sering berubah; mesin lama = gagal). */
    fun update(ctx: Context): String {
        return try {
            ensureInit(ctx)
            val r = YoutubeDL.getInstance().updateYoutubeDL(ctx)
            Prefs.lastUpdate = System.currentTimeMillis()
            "Mesin unduh: " + (r?.toString() ?: "sudah terbaru")
        } catch (e: Exception) {
            // coba lagi nanti (±6 jam), jangan setiap unduhan
            Prefs.lastUpdate = System.currentTimeMillis() - 6L * 3600_000L
            "Gagal memperbarui: " + (e.message ?: "").take(120)
        }
    }

    fun cancel(id: String) {
        try { YoutubeDL.getInstance().destroyProcessById(id) } catch (e: Exception) { }
    }

    /** @return file hasil unduhan (di folder sementara). Folder dibiarkan bila dijeda supaya bisa dilanjutkan. */
    fun run(ctx: Context, item: Item, onProgress: (Float, String) -> Unit): File {
        ensureInit(ctx)
        // yt-dlp bawaan library cepat usang: perbarui otomatis paling sering tiap 12 jam
        if (System.currentTimeMillis() - Prefs.lastUpdate > 12L * 3600_000L) {
            onProgress(0f, "Memperbarui mesin unduh…")
            update(ctx)
        }
        val dir = Storage.ytDir(ctx, item.id)
        dir.mkdirs()
        val req = YoutubeDLRequest(item.url)
        req.addOption("-o", dir.absolutePath + "/%(title).120B [%(id)s].%(ext)s")
        req.addOption("--no-playlist")
        req.addOption("--no-mtime")
        req.addOption("--socket-timeout", "30")
        req.addOption("--retries", "5")
        req.addOption("--fragment-retries", "5")
        if (item.ref.isNotEmpty()) {   // datang dari browser SDM: Referer + cookie halaman
            req.addOption("--referer", item.ref)
            val ck = Http.cookieFor(item.url) ?: Http.cookieFor(item.ref)
            if (!ck.isNullOrEmpty()) req.addOption("--add-header", "Cookie:" + ck)
        }
        if (item.mode == Mode.AUDIO) {
            req.addOption("-f", "ba/b")
            req.addOption("-x")
            req.addOption("--audio-format", "mp3")
            req.addOption("--audio-quality", item.abr.toString() + "K")
        } else {
            req.addOption("-f", "bv*+ba/b")
            val h = item.height
            req.addOption("-S", if (h > 0) "res:$h,ext:mp4:m4a" else "ext:mp4:m4a")
            req.addOption("--merge-output-format", "mp4")
        }
        onProgress(0f, "Menghubungi situs…")
        YoutubeDL.getInstance().execute(req, item.id) { p, _, line ->
            onProgress(if (p < 0f) 0f else p / 100f, line.take(120))
        }
        return biggest(dir) ?: throw IllegalStateException("Tidak ada file hasil unduhan")
    }

    private fun biggest(dir: File): File? =
        dir.listFiles { f -> f.isFile && !f.name.endsWith(".part") && !f.name.endsWith(".ytdl") && !f.name.endsWith(".temp") }
            ?.maxByOrNull { it.length() }
}

/** Ubah galat teknis menjadi kalimat yang berguna. */
object Errors {
    const val NEED_BROWSER = "Ketuk icon browser disamping, lalu putar video"

    /** Juga mengenali pesan versi lama yang tersimpan di daftar. */
    fun needsBrowser(note: String): Boolean = note.startsWith(NEED_BROWSER) || note.startsWith("Halaman ini perlu dibuka")

    fun friendly(e: Throwable): String {
        val m = e.message ?: ""
        val low = m.lowercase()
        val detail = m.lines().lastOrNull { it.isNotBlank() }?.take(160) ?: ""
        if (e is HttpException) {
            return when (e.code) {
                401 -> "Perlu login (HTTP 401)"
                403 -> "Akses ditolak oleh server (HTTP 403)"
                404 -> "File tidak ditemukan (HTTP 404)"
                410 -> "Tautan sudah kedaluwarsa (HTTP 410)"
                429 -> "Terlalu banyak permintaan, coba lagi nanti (HTTP 429)"
                in 500..599 -> "Server bermasalah (HTTP ${e.code})"
                else -> "Server menjawab HTTP ${e.code}"
            }
        }
        if (e is UnknownHostException) return "Tidak ada koneksi internet atau alamat situs tidak ditemukan"
        if (e is SocketTimeoutException) return "Koneksi timeout, coba lagi"
        if (e is SSLException) return "Koneksi aman (SSL) gagal: " + m.take(100)
        if (e is NotFileException) return m
        if ("no space left" in low || "enospc" in low) return "Penyimpanan HP penuh"
        if ("unsupported url" in low) return NEED_BROWSER
        val head = when {
            "sign in" in low || "not a bot" in low || "login" in low -> "Situs meminta login/verifikasi (coba Perbarui mesin di Pengaturan)"
            "private" in low -> "Video bersifat pribadi"
            "unable to resolve" in low || "network" in low || "timed out" in low -> "Koneksi bermasalah"
            "requested format" in low -> "Format yang diminta tidak tersedia (coba Perbarui mesin)"
            "http error 403" in low || "http error 429" in low -> "Situs menolak permintaan (coba lagi nanti atau Perbarui mesin)"
            "yt-dlp" in low && "gagal dimulai" in low -> "Mesin video gagal dimulai"
            else -> "Gagal mengunduh"
        }
        return if (detail.isNotBlank()) "$head — $detail" else head
    }
}
