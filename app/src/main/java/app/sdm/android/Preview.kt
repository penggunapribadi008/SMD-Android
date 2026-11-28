package app.sdm.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.URL

/** Pratinjau sebelum mengunduh: judul + gambar sampul/frame video. */
class Preview(val title: String, val thumb: Bitmap?)

/** Satu potongan HLS: alamat + (opsional) header Range bila playlist memakai BYTERANGE. */
class HlsSeg(val url: String, val range: String?)
class HlsMedia(val init: HlsSeg?, val first: HlsSeg?, val encrypted: Boolean)

object Previews {
    private fun scaleMax(b: Bitmap, max: Int): Bitmap {
        val m = maxOf(b.width, b.height)
        if (m <= max) return b
        val f = max.toFloat() / m.toFloat()
        return Bitmap.createScaledBitmap(b, maxOf(1, (b.width * f).toInt()), maxOf(1, (b.height * f).toInt()), true)
    }

    private fun readLimited(ins: java.io.InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = ins.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > limit) return null
        }
        return out.toByteArray()
    }

    fun fetchBitmap(url: String, ref: String): Bitmap? {
        if (!url.startsWith("http")) return null
        return try {
            val c = Http.open(url, null, ref)
            try {
                if (c.responseCode >= 400) return null
                val bytes = c.inputStream.use { readLimited(it, 4_000_000) } ?: return null
                val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                scaleMax(b, 480)
            } finally {
                try { c.disconnect() } catch (e: Exception) { }
            }
        } catch (e: Exception) { null }
    }

    /** Frame dari video yang alamatnya langsung (mp4, dll.), dengan Referer/cookie bila dari browser SDM. Maks ±9 detik. */
    fun forVideoFile(url: String, ref: String): Preview? {
        var result: Bitmap? = null
        val t = Thread {
            val r = MediaMetadataRetriever()
            try {
                val h = HashMap<String, String>()
                h["User-Agent"] = Http.UA
                if (ref.isNotEmpty()) {
                    h["Referer"] = ref
                    val ck = Http.cookieFor(url)
                    if (!ck.isNullOrEmpty()) h["Cookie"] = ck
                }
                r.setDataSource(url, h)
                result = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0L)
            } catch (e: Exception) {
            } finally {
                try { r.release() } catch (e: Exception) { }
            }
        }
        t.start()
        t.join(9000)
        val b = result ?: return null
        return Preview("", scaleMax(b, 480))
    }

    private fun outOf(resp: Any?): String? =
        try { resp?.javaClass?.getMethod("getOut")?.invoke(resp) as? String } catch (e: Exception) { null }

    /** Judul + sampul dari yt-dlp (TikTok, Reels, Shorts, dll.). */
    fun forMedia(ctx: Context, url: String, ref: String): Preview? {
        return try {
            Downloader.ensureInit(ctx)
            val req = YoutubeDLRequest(url)
            req.addOption("--dump-single-json")
            req.addOption("--no-playlist")
            req.addOption("--skip-download")
            req.addOption("--no-warnings")
            req.addOption("--socket-timeout", "15")
            if (ref.isNotEmpty()) {
                req.addOption("--referer", ref)
                val ck = Http.cookieFor(url) ?: Http.cookieFor(ref)
                if (!ck.isNullOrEmpty()) req.addOption("--add-header", "Cookie:" + ck)
            }
            val resp = YoutubeDL.getInstance().execute(req, "preview-" + System.nanoTime(), null)
            val out = outOf(resp) ?: return null
            val line = out.lines().lastOrNull { it.trim().startsWith("{") } ?: return null
            val o = JSONObject(line)
            val title = o.optString("title", "")
            var thumb = o.optString("thumbnail", "")
            if (thumb.isBlank()) {
                val arr = o.optJSONArray("thumbnails")
                if (arr != null && arr.length() > 0) thumb = arr.getJSONObject(arr.length() - 1).optString("url", "")
            }
            Preview(title, if (thumb.isNotBlank()) fetchBitmap(thumb, "") else null)
        } catch (e: Exception) { null }
    }

    private fun decode(s: String): String =
        s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'").replace("&lt;", "<").replace("&gt;", ">").trim()

    /** (judul, alamat gambar) dari meta og:title / og:image / <title>. */
    fun parseOg(html: String): Pair<String, String> {
        val opt = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        fun meta(prop: String): String {
            val a = Regex("<meta[^>]+(?:property|name)=[\"']$prop[\"'][^>]*content=[\"']([^\"']*)[\"']", opt).find(html)
            if (a != null) return a.groupValues[1]
            val b = Regex("<meta[^>]+content=[\"']([^\"']*)[\"'][^>]*(?:property|name)=[\"']$prop[\"']", opt).find(html)
            return b?.groupValues?.get(1) ?: ""
        }
        var title = meta("og:title")
        if (title.isBlank()) title = Regex("<title[^>]*>(.*?)</title>", opt).find(html)?.groupValues?.get(1) ?: ""
        return Pair(decode(title), decode(meta("og:image")))
    }

    /** Pratinjau halaman web (sampul og:image + judul), untuk tautan yang bukan file langsung. */
    fun forPage(url: String, ref: String): Preview? {
        return try {
            val c = Http.open(url, null, ref)
            try {
                if (c.responseCode >= 400) return null
                val bytes = c.inputStream.use { ins ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (out.size() < 300_000) {
                        val n = ins.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                val (title, img) = parseOg(String(bytes, Charsets.UTF_8))
                val abs = if (img.isBlank()) "" else try { URL(URL(url), img).toString() } catch (e: Exception) { "" }
                if (title.isBlank() && abs.isBlank()) null else Preview(title, if (abs.isNotBlank()) fetchBitmap(abs, url) else null)
            } finally {
                try { c.disconnect() } catch (e: Exception) { }
            }
        } catch (e: Exception) { null }
    }

    // ---------- HLS (.m3u8): thumbnail dari potongan video pertama ----------

    private fun absUrl(base: String, rel: String): String = try { URL(URL(base), rel).toString() } catch (e: Exception) { rel }

    private fun rangeHeader(s: String): String? {
        val parts = s.trim().trim('"').split('@')
        val len = parts[0].toLongOrNull() ?: return null
        val off = if (parts.size > 1) (parts[1].toLongOrNull() ?: 0L) else 0L
        return "bytes=$off-${off + len - 1}"
    }

    /** Playlist induk -> alamat varian beresolusi terkecil (cukup untuk thumbnail); null bila ini bukan playlist induk. */
    fun pickVariant(master: String, base: String): String? {
        if (!master.contains("#EXT-X-STREAM-INF")) return null
        class V(val bw: Long, val res: Boolean, val url: String)
        val all = ArrayList<V>()
        val lines = master.lines()
        for (i in lines.indices) {
            val l = lines[i].trim()
            if (!l.startsWith("#EXT-X-STREAM-INF")) continue
            val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE - 1
            var j = i + 1
            while (j < lines.size && (lines[j].isBlank() || lines[j].trim().startsWith("#"))) j++
            if (j < lines.size) all.add(V(bw, l.contains("RESOLUTION="), absUrl(base, lines[j].trim())))
        }
        if (all.isEmpty()) return null
        val withRes = all.filter { it.res }
        val pool = if (withRes.isNotEmpty()) withRes else all   // lewati varian audio-saja
        return pool.minByOrNull { it.bw }?.url
    }

    /** Playlist media -> segmen inisialisasi (EXT-X-MAP), segmen pertama, dan apakah terenkripsi. */
    fun parseMedia(text: String, base: String): HlsMedia {
        var init: HlsSeg? = null
        var first: HlsSeg? = null
        var enc = false
        var pending: String? = null
        for (raw in text.lines()) {
            val l = raw.trim()
            if (l.startsWith("#EXT-X-KEY")) {
                if (!l.contains("METHOD=NONE")) enc = true
            } else if (l.startsWith("#EXT-X-MAP")) {
                val uri = Regex("URI=\"([^\"]+)\"").find(l)?.groupValues?.get(1)
                val br = Regex("BYTERANGE=\"([^\"]+)\"").find(l)?.groupValues?.get(1)
                if (uri != null) init = HlsSeg(absUrl(base, uri), if (br != null) rangeHeader(br) else null)
            } else if (l.startsWith("#EXT-X-BYTERANGE:")) {
                pending = rangeHeader(l.substringAfter(':'))
            } else if (l.isNotEmpty() && !l.startsWith("#") && first == null) {
                first = HlsSeg(absUrl(base, l), pending)
            }
        }
        return HlsMedia(init, first, enc)
    }

    private fun fetchText(url: String, ref: String, limit: Int): String? {
        val c = Http.open(url, null, ref)
        try {
            if (c.responseCode >= 400) return null
            val bytes = c.inputStream.use { readLimited(it, limit) } ?: return null
            return String(bytes, Charsets.UTF_8)
        } finally {
            try { c.disconnect() } catch (e: Exception) { }
        }
    }

    private fun copySeg(seg: HlsSeg, ref: String, out: OutputStream, limit: Int) {
        val c = Http.open(seg.url, seg.range, ref)
        try {
            if (c.responseCode >= 400) throw java.io.IOException("HTTP " + c.responseCode)
            c.inputStream.use { ins ->
                val buf = ByteArray(32 * 1024)
                var total = 0
                while (total < limit) {
                    val n = ins.read(buf, 0, minOf(buf.size, limit - total))
                    if (n < 0) break
                    out.write(buf, 0, n)
                    total += n
                }
            }
        } finally {
            try { c.disconnect() } catch (e: Exception) { }
        }
    }

    /**
     * Thumbnail dari stream HLS: ambil playlist (varian terkecil), unduh segmen inisialisasi + segmen pertama
     * (beberapa ratus KB), gabungkan ke berkas sementara, lalu ambil satu frame. Stream terenkripsi / DASH: null.
     */
    fun forHls(ctx: Context, url: String, ref: String): Preview? {
        return try {
            var text = fetchText(url, ref, 512_000) ?: return null
            var base = url
            val variant = pickVariant(text, base)
            if (variant != null) {
                text = fetchText(variant, ref, 512_000) ?: return null
                base = variant
            }
            val media = parseMedia(text, base)
            if (media.encrypted) return null
            val seg = media.first ?: return null
            val dir = File(ctx.cacheDir, "thumbs")
            dir.mkdirs()
            val ext = if (seg.url.substringBefore('?').lowercase().endsWith(".ts")) "ts" else "mp4"
            val tmp = File(dir, "hls-" + System.nanoTime() + "." + ext)
            try {
                FileOutputStream(tmp).use { os ->
                    val init = media.init
                    if (init != null) copySeg(init, ref, os, 2_000_000)
                    copySeg(seg, ref, os, 4_000_000)
                }
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(tmp.absolutePath)
                    val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: "0").toLongOrNull() ?: 0L
                    val at = if (dur > 0L) minOf(1_000_000L, dur * 500L) else 0L
                    val b = r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0L)
                    if (b == null) null else Preview("", scaleMax(b, 480))
                } finally {
                    try { r.release() } catch (e: Exception) { }
                }
            } finally {
                try { tmp.delete() } catch (e: Exception) { }
            }
        } catch (e: Exception) { null }
    }
}
