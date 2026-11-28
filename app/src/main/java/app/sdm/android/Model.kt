package app.sdm.android

import java.net.URI
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class Mode { VIDEO, AUDIO }

/** AUTO = tentukan sendiri (file langsung atau situs video). FILE = file biasa. MEDIA = lewat yt-dlp. */
enum class Kind { AUTO, FILE, MEDIA }

enum class St { QUEUED, RUNNING, PAUSED, DONE, FAILED }

data class Item(
    val id: String,
    val url: String,
    val name: String,
    val host: String,
    val kind: Kind,
    val mode: Mode,
    val height: Int,
    val st: St,
    val progress: Float,
    val done: Long,
    val size: Long,
    val speed: Long,
    val note: String,
    val uri: String?,
    val time: Long,
    val segs: String,
    val cat: String,
    val ref: String = "",      // halaman asal (Referer) bila datang dari browser SDM
    val abr: Int = 192,        // bitrate audio (kbps) untuk unduhan Audio
    val origin: String = "",   // tautan awal yang dibuka di browser SDM (untuk membersihkan item gagalnya)
    val custom: String = "",   // nama file pilihan pengguna (kosong = nama dari server/judul video)
)

/** Format tampilan, kategori, dan ikon jenis file: disamakan dengan versi PC. */
object Fmt {
    private val BULAN = arrayOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")

    fun nf(v: Double, dec: Int): String = String.format(Locale.US, "%." + dec + "f", v).replace('.', ',')

    fun size(b: Long): String = when {
        b <= 0L -> "—"
        b >= 1_073_741_824L -> nf(b / 1_073_741_824.0, 2) + " GB"
        b >= 1_048_576L -> nf(b / 1_048_576.0, if (b >= 104_857_600L) 0 else 1) + " MB"
        b >= 1024L -> nf(b / 1024.0, 0) + " KB"
        else -> "$b B"
    }

    fun speed(bps: Long): String =
        if (bps < 1_048_576L) nf(bps / 1024.0, 0) + " KB/s" else nf(bps / 1_048_576.0, 1) + " MB/s"

    fun time(sec: Long): String = when {
        sec < 0L -> "—"
        sec < 60L -> "$sec dtk"
        sec < 3600L -> (sec / 60).toString() + " mnt"
        else -> (sec / 3600).toString() + " j " + ((sec % 3600) / 60).toString() + " mnt"
    }

    fun date(ts: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        return c.get(Calendar.DAY_OF_MONTH).toString() + " " + BULAN[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR)
    }

    fun dateTime(ts: Long): String {
        val c = Calendar.getInstance()
        c.timeInMillis = ts
        return date(ts) + " " + String.format(Locale.US, "%02d.%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    private fun dayNo(ts: Long): Long = (ts + TimeZone.getDefault().getOffset(ts)) / 86_400_000L

    /** 0 semua, 1 hari ini, 2 kemarin, 3 7 hari terakhir, 4 30 hari terakhir */
    fun dateOk(ts: Long, f: Int): Boolean {
        if (f == 0) return true
        val today = dayNo(System.currentTimeMillis())
        val day = dayNo(ts)
        return when (f) {
            1 -> day == today
            2 -> day == today - 1
            3 -> day >= today - 6
            4 -> day >= today - 29
            else -> true
        }
    }

    fun dateLabel(f: Int): String = when (f) {
        1 -> "Hari ini"
        2 -> "Kemarin"
        3 -> "7 hari terakhir"
        4 -> "30 hari terakhir"
        else -> "Semua tanggal"
    }

    fun statusText(s: St): String = when (s) {
        St.RUNNING -> "Berjalan"
        St.PAUSED -> "Dijeda"
        St.QUEUED -> "Antrian"
        St.DONE -> "Selesai"
        St.FAILED -> "Gagal"
    }

    // ---- kategori (sama dengan PC) ----
    val CATS: List<Triple<String, String, String>> = listOf(
        Triple("compressed", "Compressed", "archive"),
        Triple("program", "Program", "app"),
        Triple("video", "Video", "video"),
        Triple("music", "Music", "music"),
        Triple("document", "Document", "file"),
    )

    fun catLabel(k: String): String = CATS.firstOrNull { it.first == k }?.second ?: "Document"
    fun catIcon(k: String): String = CATS.firstOrNull { it.first == k }?.third ?: "file"

    fun ext(name: String): String = if (name.contains('.')) name.substringAfterLast('.').lowercase() else ""

    fun category(name: String): String = when (ext(name)) {
        "zip", "rar", "7z", "gz", "tgz", "tar", "bz2", "xz", "iso" -> "compressed"
        "exe", "msi", "dmg", "pkg", "deb", "rpm", "apk", "aab", "xapk", "appimage", "msix" -> "program"
        "mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "ts", "m3u8", "mpg", "mpeg", "3gp" -> "video"
        "mp3", "flac", "aac", "wav", "ogg", "m4a", "wma", "opus" -> "music"
        else -> "document"
    }

    /** Label kolom "Type": ekstensi huruf besar, atau "—". */
    fun typeLabel(name: String): String {
        val e = ext(name)
        return if (e.isEmpty() || e.length > 6) "—" else e.uppercase()
    }

    /** Ikon + warna (ARGB) menurut jenis file, sama dengan PC. */
    fun fileType(name: String): Pair<String, Long> = when (ext(name)) {
        "exe", "msi", "msix", "bat", "cmd" -> Pair("t-exe", 0xFF3B82F6L)
        "zip", "rar", "7z", "gz", "tgz", "tar", "bz2", "xz" -> Pair("t-zip", 0xFFF59E0BL)
        "iso", "img", "dmg" -> Pair("t-iso", 0xFF94A3B8L)
        "apk", "aab", "xapk", "deb", "rpm", "pkg", "appimage" -> Pair("t-apk", 0xFF22C55EL)
        "pdf" -> Pair("t-pdf", 0xFFEF4444L)
        "doc", "docx", "odt", "rtf" -> Pair("t-doc", 0xFF2563EBL)
        "xls", "xlsx", "csv", "ods" -> Pair("t-xls", 0xFF16A34AL)
        "ppt", "pptx", "odp" -> Pair("t-ppt", 0xFFF97316L)
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "ico", "tif", "tiff", "avif" -> Pair("t-img", 0xFFA855F7L)
        "mp4", "mkv", "webm", "avi", "mov", "flv", "wmv", "ts", "m3u8", "mpg", "mpeg", "3gp" -> Pair("t-video", 0xFFEC4899L)
        "mp3", "flac", "aac", "wav", "ogg", "m4a", "wma", "opus" -> Pair("t-audio", 0xFF14B8A6L)
        "txt", "md", "log", "json", "xml", "ini" -> Pair("t-text", 0xFF94A3B8L)
        "js", "py", "rs", "html", "css", "java", "c", "cpp", "cs", "go", "sh", "kt" -> Pair("t-code", 0xFF06B6D4L)
        else -> Pair("t-file", 0xFF8A94A6L)
    }

    fun sanitize(n: String): String {
        val s = n.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trim('.')
        val t = if (s.length > 150) s.take(150) else s
        return if (t.isBlank()) "unduhan" else t
    }

    /** Nama akhir: nama pilihan pengguna; ekstensi asli ditambahkan bila pengguna tidak menulis ekstensi. */
    fun finalName(custom: String, original: String): String {
        if (custom.isBlank()) return original
        val c = sanitize(custom)
        val ce = ext(c)
        val oe = ext(original)
        val hasExt = ce.isNotEmpty() && (ce == oe || fileType(c).first != "t-file")
        return if (hasExt || oe.isEmpty()) c else "$c.$oe"
    }

    fun hostOf(url: String): String =
        try { URI(url).host?.removePrefix("www.") ?: url } catch (e: Exception) { url }
}
