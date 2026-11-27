package app.sdm.android

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File

/** Berkas sementara (.part) dan penyimpanan akhir ke Download/SDM/<Kategori> lewat MediaStore. */
object Storage {
    fun tmpDir(ctx: Context): File {
        val base = ctx.getExternalFilesDir(null) ?: ctx.filesDir
        val d = File(base, "tmp")
        d.mkdirs()
        return d
    }

    fun partFile(ctx: Context, id: String): File = File(tmpDir(ctx), "$id.part")
    fun ytDir(ctx: Context, id: String): File = File(tmpDir(ctx), "yt-$id")

    fun clean(ctx: Context, id: String) {
        try { partFile(ctx, id).delete() } catch (e: Exception) { }
        try { ytDir(ctx, id).deleteRecursively() } catch (e: Exception) { }
    }

    fun folderOf(cat: String): String = when (cat) {
        "compressed" -> "Compressed"
        "program" -> "Program"
        "video" -> "Video"
        "music" -> "Music"
        else -> "Document"
    }

    fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(Fmt.ext(name)) ?: "application/octet-stream"

    /** Salin ke Download/SDM/<Kategori>. Tidak butuh izin penyimpanan di Android 10+. */
    fun save(ctx: Context, f: File, name: String, cat: String): String {
        val cr = ctx.contentResolver
        val v = ContentValues()
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        v.put(MediaStore.MediaColumns.MIME_TYPE, mimeOf(name))
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/SDM/" + folderOf(cat))
        v.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("Tidak bisa membuat file di folder Download")
        try {
            val out = cr.openOutputStream(uri) ?: throw java.io.IOException("Tidak bisa menulis ke folder Download")
            out.use { o -> f.inputStream().use { it.copyTo(o, 256 * 1024) } }
        } catch (e: Exception) {
            try { cr.delete(uri, null, null) } catch (x: Exception) { }
            throw e
        }
        val v2 = ContentValues()
        v2.put(MediaStore.MediaColumns.IS_PENDING, 0)
        cr.update(uri, v2, null, null)
        return uri.toString()
    }

    fun deleteUri(ctx: Context, uri: String?): Boolean {
        if (uri == null) return false
        return try { ctx.contentResolver.delete(Uri.parse(uri), null, null) > 0 } catch (e: Exception) { false }
    }

    fun exists(ctx: Context, uri: String?): Boolean {
        if (uri == null) return false
        return try {
            ctx.contentResolver.query(Uri.parse(uri), arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count > 0 } ?: false
        } catch (e: Exception) { false }
    }
}
