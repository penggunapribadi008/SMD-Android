package app.sdm.android

import android.content.Context
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong

class StoppedException : RuntimeException("dihentikan")
class NotFileException(msg: String) : RuntimeException(msg)
class HttpException(val code: Int) : IOException("HTTP $code")

class Meta(val url: String, val name: String, val size: Long, val ranges: Boolean, val mime: String)

/** Pembatas kecepatan global (Pengaturan > Batas kecepatan). */
object Limiter {
    private var next = 0L
    fun take(bytes: Int) {
        val kb = Prefs.limitKB
        if (kb <= 0) return
        val cost = bytes * 1_000_000_000L / (kb * 1024L)
        var wait = 0L
        synchronized(this) {
            val now = System.nanoTime()
            val start = if (next > now) next else now
            next = start + cost
            wait = start - now
        }
        if (wait > 1_000_000L) {
            try { Thread.sleep(wait / 1_000_000L, (wait % 1_000_000L).toInt()) } catch (e: InterruptedException) { }
        }
    }
}

object Http {
    const val UA = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    /** Buka koneksi dan ikuti redirect secara manual (termasuk http <-> https yang tidak diikuti otomatis). */
    fun cookieFor(url: String): String? =
        try { CookieManager.getInstance().getCookie(url) } catch (e: Exception) { null }

    fun open(start: String, range: String?, ref: String = "", track: ((HttpURLConnection) -> Unit)? = null): HttpURLConnection {
        var u = start
        for (hop in 0..8) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000
            c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.useCaches = false
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "*/*")
            c.setRequestProperty("Accept-Encoding", "identity")
            if (range != null) c.setRequestProperty("Range", range)
            if (ref.isNotEmpty()) {   // unduhan dari browser SDM: kirim Referer + cookie seperti browser
                c.setRequestProperty("Referer", ref)
                val ck = cookieFor(u)
                if (!ck.isNullOrEmpty()) c.setRequestProperty("Cookie", ck)
            }
            if (track != null) track(c)
            val code = c.responseCode
            if (code in 300..399 && code != 304) {
                val loc = c.getHeaderField("Location")
                c.disconnect()
                if (loc.isNullOrBlank()) throw IOException("Pengalihan (redirect) tanpa tujuan")
                u = URL(URL(u), loc).toString()
                continue
            }
            return c
        }
        throw IOException("Terlalu banyak pengalihan (redirect)")
    }
}

object Probe {
    /** Apakah isi (tipe + ukuran) ini media yang layak diunduh? Gambar, skrip, dan halaman ditolak. */
    fun isMedia(mime: String, size: Long): Boolean {
        val m = mime.lowercase()
        if (m.startsWith("image/") || m.startsWith("text/") || m.contains("javascript") || m.contains("json") || m.contains("html")) return false
        return m.startsWith("video/") || m.startsWith("audio/") || m.contains("mpegurl") || m.contains("dash+xml") ||
            (m == "application/octet-stream" && size > 500_000L)
    }

    private fun nameFrom(url: String, cd: String?, mime: String): String {
        var n = ""
        if (cd != null) {
            val star = Regex("filename\\*\\s*=\\s*(?:UTF-8|utf-8)''([^;]+)").find(cd)
            if (star != null) {
                n = try { URLDecoder.decode(star.groupValues[1].trim(), "UTF-8") } catch (e: Exception) { "" }
            }
            if (n.isBlank()) {
                val plain = Regex("filename\\s*=\\s*\"?([^\";]+)\"?").find(cd)
                if (plain != null) n = plain.groupValues[1].trim()
            }
        }
        if (n.isBlank()) {
            n = try { URLDecoder.decode(URL(url).path.substringAfterLast('/'), "UTF-8") } catch (e: Exception) { "" }
        }
        if (n.isBlank()) n = Fmt.hostOf(url)
        var name = Fmt.sanitize(n)
        if (!name.contains('.') && mime.isNotEmpty()) {
            val e = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (e != null) name = "$name.$e"
        }
        return name
    }

    /** Periksa tautan: nama, ukuran, dukungan unduh bertahap (Range). Melempar NotFileException bila itu halaman web. */
    fun run(url: String, ref: String = "", track: ((HttpURLConnection) -> Unit)? = null): Meta {
        var c = Http.open(url, "bytes=0-0", ref, track)
        try {
            var code = c.responseCode
            if (code >= 400) {
                c.disconnect()
                c = Http.open(url, null, ref, track)
                code = c.responseCode
            }
            if (code >= 400) throw HttpException(code)
            val mime = (c.contentType ?: "").substringBefore(';').trim().lowercase()
            val cd = c.getHeaderField("Content-Disposition")
            val isHtml = mime == "text/html" || mime == "application/xhtml+xml"
            if (isHtml && (cd == null || !cd.lowercase().contains("attachment"))) {
                throw NotFileException("Link ini halaman web, bukan file yang bisa diunduh langsung")
            }
            var size = -1L
            var ranges = false
            if (code == 206) {
                val total = (c.getHeaderField("Content-Range") ?: "").substringAfter('/', "").trim()
                size = total.toLongOrNull() ?: -1L
                ranges = size > 0L
            } else {
                size = c.contentLengthLong
            }
            return Meta(c.url.toString(), nameFrom(c.url.toString(), cd, mime), size, ranges, mime)
        } finally {
            try { c.disconnect() } catch (e: Exception) { }
        }
    }
}

/** Mesin unduh file langsung: beberapa koneksi sekaligus, bisa jeda/lanjut, percobaan ulang otomatis. */
class Fetcher(private val ctx: Context, private val item: Item, private val cb: Cb) {
    interface Cb {
        fun meta(name: String, size: Long)
        fun progress(done: Long, size: Long, speed: Long, segs: String)
    }

    class Seg(val start: Long, val end: Long, @Volatile var pos: Long)
    class Done(val file: File, val name: String, val size: Long)

    @Volatile private var stopped = false
    @Volatile private var halt = false
    @Volatile private var failure: Throwable? = null
    private val conns = CopyOnWriteArrayList<HttpURLConnection>()
    private val got = AtomicLong(0L)

    private fun track(c: HttpURLConnection) { conns.add(c) }

    private fun cutAll() {
        for (c in conns) { try { c.disconnect() } catch (e: Exception) { } }
    }

    /** Jeda/batal dari thread lain. */
    fun stop() {
        stopped = true
        halt = true
        cutAll()
    }

    private fun encode(segs: List<Seg>): String = segs.joinToString(";") { "${it.start}:${it.end}:${it.pos}" }

    private fun decode(text: String, size: Long): List<Seg>? {
        return try {
            val list = text.split(';').map {
                val p = it.split(':')
                Seg(p[0].toLong(), p[1].toLong(), p[2].toLong())
            }
            if (list.isEmpty() || list.last().end != size - 1) null
            else if (list.any { s -> s.pos < s.start || s.pos > s.end + 1 }) null
            else list
        } catch (e: Exception) { null }
    }

    private fun pick(m: Meta): Int {
        if (!m.ranges || m.size < 2L * 1024 * 1024) return 1
        val wanted = Prefs.connections.coerceIn(1, 8)
        val bySize = (m.size / (1024L * 1024L)).toInt().coerceAtLeast(1)
        return if (wanted < bySize) wanted else bySize
    }

    private fun split(size: Long, n: Int): List<Seg> {
        if (size <= 0L) return listOf(Seg(0L, -1L, 0L))
        val per = size / n
        return (0 until n).map { i ->
            val s = i * per
            Seg(s, if (i == n - 1) size - 1 else s + per - 1, s)
        }
    }

    fun run(): Done {
        val part = Storage.partFile(ctx, item.id)
        val m = Probe.run(item.url, item.ref) { c -> track(c) }
        if (stopped) throw StoppedException()
        cb.meta(m.name, m.size)

        var segs: List<Seg>? = null
        if (m.ranges && item.segs.isNotEmpty() && item.size == m.size && part.exists() && part.length() == m.size) {
            segs = decode(item.segs, m.size)
        }
        if (segs == null) {
            part.delete()
            if (m.ranges && m.size > 0L) RandomAccessFile(part, "rw").use { it.setLength(m.size) }
            segs = split(m.size, pick(m))
        }
        val list: List<Seg> = segs
        got.set(list.sumOf { it.pos - it.start })

        val pool = Executors.newFixedThreadPool(list.size)
        val futures = ArrayList<Future<*>>()
        try {
            for (s in list) futures.add(pool.submit(Runnable { worker(s, m, part) }))
            var lastT = System.nanoTime()
            var lastGot = got.get()
            var speed = 0L
            while (true) {
                try { Thread.sleep(250) } catch (e: InterruptedException) { stop() }
                val now = System.nanoTime()
                val g = got.get()
                val inst = if (now > lastT) (g - lastGot) * 1_000_000_000L / (now - lastT) else 0L
                speed = if (speed == 0L) inst else (speed * 6 + inst * 4) / 10
                lastT = now; lastGot = g
                cb.progress(g, m.size, if (stopped) 0L else speed, if (m.ranges) encode(list) else "")
                if (failure != null || stopped) break
                if (futures.all { it.isDone }) break
            }
        } finally {
            halt = true
            cutAll()
            pool.shutdownNow()
        }
        if (stopped) throw StoppedException()
        val f = failure
        if (f != null) throw f
        for (s in list) {
            if (s.end >= 0L && s.pos <= s.end) throw IOException("Unduhan belum lengkap")
        }
        val total = if (m.size > 0L) m.size else part.length()
        if (m.size > 0L && part.length() != m.size) throw IOException("Ukuran file tidak cocok (${part.length()} dari ${m.size})")
        cb.progress(total, total, 0L, "")
        return Done(part, m.name, total)
    }

    private fun worker(s: Seg, m: Meta, part: File) {
        var fails = 0
        val raf = RandomAccessFile(part, "rw")
        try {
            while (!halt && (s.end < 0L || s.pos <= s.end)) {
                val before = s.pos
                try {
                    pull(s, m, raf)
                    if (s.end < 0L) break
                } catch (e: IOException) {
                    if (halt) break
                    if (s.pos > before) fails = 0
                    fails++
                    val fatal = e is HttpException && e.code in 400..499 && e.code != 408 && e.code != 429
                    if (fails > 6 || fatal) { failure = e; halt = true; cutAll(); break }
                    if (!m.ranges) {   // tanpa Range: ulang dari awal
                        got.addAndGet(-(s.pos - s.start))
                        s.pos = s.start
                        raf.setLength(0L)
                    }
                    try { Thread.sleep(minOf(1000L * fails, 5000L)) } catch (x: InterruptedException) { break }
                } catch (e: RuntimeException) {
                    failure = e; halt = true; cutAll(); break
                }
            }
        } finally {
            try { raf.close() } catch (e: Exception) { }
        }
    }

    private fun pull(s: Seg, m: Meta, raf: RandomAccessFile) {
        val range = if (m.ranges) "bytes=" + s.pos + "-" + (if (s.end >= 0L) s.end.toString() else "") else null
        val c = Http.open(m.url, range, item.ref) { x -> track(x) }
        try {
            val code = c.responseCode
            if (code >= 400) throw HttpException(code)
            if (m.ranges) {
                if (code != 206) throw IOException("Server berhenti mendukung unduh bertahap (HTTP $code)")
                val cr = c.getHeaderField("Content-Range") ?: ""
                val from = Regex("bytes\\s+(\\d+)-").find(cr)?.groupValues?.get(1)?.toLongOrNull()
                if (from != null && from != s.pos) throw IOException("Server mengirim bagian file yang salah")
            }
            val ins = c.inputStream
            val buf = ByteArray(64 * 1024)
            raf.seek(s.pos)
            while (!halt) {
                var want = buf.size
                if (s.end >= 0L) {
                    val left = s.end - s.pos + 1
                    if (left <= 0L) break
                    if (left < want) want = left.toInt()
                }
                val n = ins.read(buf, 0, want)
                if (n < 0) break
                Limiter.take(n)
                raf.write(buf, 0, n)
                s.pos += n
                got.addAndGet(n.toLong())
            }
            if (!halt && s.end >= 0L && s.pos <= s.end) throw IOException("Koneksi terputus sebelum selesai")
        } finally {
            conns.remove(c)
            try { c.disconnect() } catch (e: Exception) { }
        }
    }
}
