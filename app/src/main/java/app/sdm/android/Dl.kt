package app.sdm.android

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import java.net.URI
import java.util.UUID

/** Pintu masuk tunggal: dari Bagikan, clipboard, atau kolom tempel di aplikasi. */
object Dl {
    const val ACTION_RUN = "app.sdm.android.RUN"
    const val ACTION_CANCEL = "app.sdm.android.CANCEL"
    const val EXTRA_ID = "id"

    private val rx = Regex("""https?://[^\s<>"']+""")

    /** Ambil link pertama dari teks bagikan (TikTok/IG menyertakan kalimat di sekitar link). */
    fun extract(text: String?): String? =
        text?.let { rx.find(it)?.value?.trimEnd('.', ',', ')', ']', '!') }

    fun host(url: String): String =
        try { URI(url).host?.removePrefix("www.") ?: url } catch (e: Exception) { url }

    fun readClip(ctx: Context): String? = try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
    } catch (e: Exception) { null }

    /** @return true bila ada link di teks (unduhan dimulai atau sudah berjalan). */
    fun enqueue(ctx: Context, text: String?, mode: Mode = Prefs.mode): Boolean {
        val url = extract(text) ?: return false
        val dup = Store.items.value.any { it.url == url && (it.st == St.QUEUED || it.st == St.RUNNING) }
        if (!dup) {
            val item = Item(UUID.randomUUID().toString(), url, host(url), mode, St.QUEUED, 0f, "Menunggu", null, System.currentTimeMillis())
            Store.add(item)
            act(ctx, ACTION_RUN, item.id)
        }
        return true
    }

    fun retry(ctx: Context, id: String) {
        Store.update(id) { it.copy(st = St.QUEUED, progress = 0f, note = "Menunggu") }
        act(ctx, ACTION_RUN, id)
    }

    fun cancel(ctx: Context, id: String) = act(ctx, ACTION_CANCEL, id)

    private fun act(ctx: Context, action: String, id: String) {
        val i = Intent(ctx.applicationContext, DownloadService::class.java).setAction(action).putExtra(EXTRA_ID, id)
        ContextCompat.startForegroundService(ctx.applicationContext, i)
    }
}
