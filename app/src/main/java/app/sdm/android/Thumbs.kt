package app.sdm.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/** Thumbnail video untuk daftar unduhan: dibuat dari satu frame video, disimpan sebagai JPEG kecil di cache aplikasi. */
object Thumbs {
    private val failed: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    private fun dir(ctx: Context): File {
        val d = File(ctx.cacheDir, "thumbs")
        d.mkdirs()
        return d
    }

    fun file(ctx: Context, id: String): File = File(dir(ctx), "$id.jpg")

    fun delete(ctx: Context, id: String) {
        try { file(ctx, id).delete() } catch (e: Exception) { }
        failed.remove(id)
    }

    /** Dipanggil saat unduhan selesai (dari berkas sementara, sebelum dihapus). */
    fun fromFile(ctx: Context, id: String, f: File): Boolean = grab(ctx, id) { it.setDataSource(f.absolutePath) }

    /** Untuk video yang sudah ada di Download/SDM (mis. diunduh sebelum fitur ini ada). */
    fun fromUri(ctx: Context, id: String, uri: String): Boolean = grab(ctx, id) { it.setDataSource(ctx, Uri.parse(uri)) }

    /** Thumbnail siap pakai; dibuat bila belum ada. null bila tidak bisa (mis. bukan video). */
    fun put(ctx: Context, id: String, bmp: Bitmap): Boolean = save(ctx, id, bmp)

    fun load(ctx: Context, id: String, uri: String?, generate: Boolean = true): Bitmap? {
        val f = file(ctx, id)
        if (!f.exists()) {
            if (!generate || uri == null || id in failed) return null
            if (!fromUri(ctx, id, uri)) { failed.add(id); return null }
        }
        return try { BitmapFactory.decodeFile(f.absolutePath) } catch (e: Exception) { null }
    }

    private fun grab(ctx: Context, id: String, source: (MediaMetadataRetriever) -> Unit): Boolean {
        val r = MediaMetadataRetriever()
        try {
            source(r)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: "0").toLongOrNull() ?: 0L
            val at = if (dur > 0L) minOf(1_000_000L, dur * 500L) else 0L   // ±1 detik (dalam mikrodetik), atau tengah bila video pendek
            val bmp = r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0L) ?: return false
            return save(ctx, id, bmp)
        } catch (e: Exception) {
            return false
        } finally {
            try { r.release() } catch (e: Exception) { }
        }
    }

    private fun save(ctx: Context, id: String, src: Bitmap): Boolean {
        val maxW = 360
        val bmp = if (src.width > maxW) Bitmap.createScaledBitmap(src, maxW, src.height * maxW / src.width, true) else src
        return try {
            file(ctx, id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        } catch (e: Exception) { false }
    }
}
