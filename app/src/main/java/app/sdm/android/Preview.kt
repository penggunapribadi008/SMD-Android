package app.sdm.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URL

/** Pratinjau sebelum mengunduh: judul + gambar sampul/frame video. */
class Preview(val title: String, val thumb: Bitmap?)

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
}
