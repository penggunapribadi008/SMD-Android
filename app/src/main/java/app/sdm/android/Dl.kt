package app.sdm.android

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import java.net.URL
import java.net.URLDecoder
import java.util.UUID

/** Pintu masuk tunggal: dari Bagikan, clipboard, dialog Unduhan baru, dan aksi pada daftar. */
object Dl {
    const val ACTION_RUN = "app.sdm.android.RUN"
    const val ACTION_PAUSE = "app.sdm.android.PAUSE"
    const val ACTION_CANCEL = "app.sdm.android.CANCEL"
    const val EXTRA_ID = "id"

    private val rx = Regex("""https?://[^\s<>"']+""")

    private val MEDIA_HOSTS = listOf(
        "youtube.com", "youtu.be", "tiktok.com", "instagram.com", "facebook.com", "fb.watch", "twitter.com", "x.com",
        "vimeo.com", "dailymotion.com", "twitch.tv", "reddit.com", "bilibili.com", "soundcloud.com", "pinterest.com",
        "threads.net", "snapchat.com", "likee.video", "ok.ru", "vk.com",
    )

    /** Ambil link pertama dari teks bagikan (TikTok/IG menyertakan kalimat di sekitar link). */
    fun extract(text: String?): String? {
        if (text == null) return null
        val m = rx.find(text) ?: return null
        return m.value.trimEnd('.', ',', ')', ']', '!')
    }

    fun host(url: String): String = Fmt.hostOf(url)

    fun isMediaUrl(url: String): Boolean {
        val h = host(url).lowercase()
        if (MEDIA_HOSTS.any { h == it || h.endsWith(".$it") }) return true
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".m3u8") || path.endsWith(".mpd")
    }

    fun guessName(url: String): String {
        val n = try { URLDecoder.decode(URL(url).path.substringAfterLast('/'), "UTF-8") } catch (e: Exception) { "" }
        return if (n.isBlank()) host(url) else Fmt.sanitize(n)
    }

    fun readClip(ctx: Context): String? = try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(ctx)?.toString() else null
    } catch (e: Exception) { null }

    /** Tambah unduhan baru dan langsung jalan. Bila tautan yang sama masih aktif/dijeda, dilanjutkan saja. */
    fun add(ctx: Context, url: String, kind: Kind, mode: Mode, height: Int, ref: String = "", abr: Int = Prefs.abr, origin: String = "",
            custom: String = "", thumb: Bitmap? = null): Item {
        val same = Store.items.firstOrNull { it.url == url && it.st != St.DONE }
        if (same != null) {
            if (same.st == St.RUNNING || same.st == St.QUEUED) return same
            // dijeda/gagal: pakai item yang sama dengan pengaturan baru (tidak menumpuk duplikat)
            Storage.clean(ctx, same.id)
            Store.update(same.id) { x ->
                x.copy(kind = kind, mode = mode, height = height, abr = abr, ref = if (ref.isNotEmpty()) ref else x.ref, custom = custom,
                    name = if (custom.isNotBlank()) Fmt.sanitize(custom) else x.name,
                    progress = 0f, done = 0L, segs = "", note = "Menunggu")
            }
            resume(ctx, same.id)
            return Store.get(same.id) ?: same
        }
        val name = if (custom.isNotBlank()) Fmt.sanitize(custom) else guessName(url)
        val cat = if (kind == Kind.MEDIA) (if (mode == Mode.AUDIO) "music" else "video") else Fmt.category(name)
        val item = Item(
            id = UUID.randomUUID().toString(), url = url, name = name, host = host(url), kind = kind, mode = mode,
            height = height, st = St.QUEUED, progress = 0f, done = 0L, size = 0L, speed = 0L, note = "Menunggu",
            uri = null, time = System.currentTimeMillis(), segs = "", cat = cat, ref = ref, abr = abr, origin = origin, custom = custom,
        )
        Store.add(item)
        if (thumb != null) Thread { Thumbs.put(ctx.applicationContext, item.id, thumb) }.start()
        act(ctx, ACTION_RUN, item.id)
        return item
    }

    /** Dari Bagikan / clipboard: situs video memakai Video/Audio bawaan, lainnya otomatis. @return true bila ada link. */
    fun enqueue(ctx: Context, text: String?): Boolean {
        val url = extract(text) ?: return false
        add(ctx, url, if (isMediaUrl(url)) Kind.MEDIA else Kind.AUTO, Prefs.mode, Prefs.height)
        return true
    }

    fun resume(ctx: Context, id: String) {
        val it = Store.get(id) ?: return
        if (it.st == St.RUNNING || it.st == St.DONE) return
        Store.update(id) { x -> x.copy(st = St.QUEUED, speed = 0L, note = "Menunggu") }
        act(ctx, ACTION_RUN, id)
    }

    fun pause(ctx: Context, id: String) {
        val it = Store.get(id) ?: return
        if (it.st != St.RUNNING && it.st != St.QUEUED) return
        if (DownloadService.running) {
            Store.update(id) { x -> x.copy(note = "Menjeda…") }
            send(ctx, ACTION_PAUSE, id)
        } else {
            Store.update(id) { x -> x.copy(st = St.PAUSED, speed = 0L, note = "Dijeda") }
        }
    }

    fun redownload(ctx: Context, id: String) {
        val it = Store.get(id) ?: return
        if (it.st == St.RUNNING) return
        Storage.deleteUri(ctx, it.uri)
        Storage.clean(ctx, id)
        Thumbs.delete(ctx, id)
        Store.update(id) { x ->
            x.copy(st = St.QUEUED, progress = 0f, done = 0L, speed = 0L, segs = "", uri = null, note = "Menunggu", time = System.currentTimeMillis())
        }
        act(ctx, ACTION_RUN, id)
    }

    fun delete(ctx: Context, ids: Collection<String>, withFile: Boolean) {
        for (id in ids) {
            val it = Store.get(id) ?: continue
            if (it.st == St.RUNNING || it.st == St.QUEUED) {
                if (DownloadService.running) send(ctx, ACTION_CANCEL, id)
            }
            if (withFile) Storage.deleteUri(ctx, it.uri)
            Storage.clean(ctx, id)
            Thumbs.delete(ctx, id)
        }
        Store.remove(ids)
    }

    private fun act(ctx: Context, action: String, id: String) {
        val i = Intent(ctx.applicationContext, DownloadService::class.java).setAction(action).putExtra(EXTRA_ID, id)
        ContextCompat.startForegroundService(ctx.applicationContext, i)
    }

    /** Pesan ke service yang sudah berjalan (tidak memulai service baru). */
    private fun send(ctx: Context, action: String, id: String) {
        val i = Intent(ctx.applicationContext, DownloadService::class.java).setAction(action).putExtra(EXTRA_ID, id)
        try { ctx.applicationContext.startService(i) } catch (e: Exception) { }
    }
}
