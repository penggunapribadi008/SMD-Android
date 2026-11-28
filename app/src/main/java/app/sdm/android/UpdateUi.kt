package app.sdm.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
private fun UpDialog(
    title: String, text: String, progress: Float?,
    primary: String?, onPrimary: () -> Unit,
    secondary: String?, onSecondary: () -> Unit,
) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(6.dp)
    Dialog(onDismissRequest = onSecondary, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(24.dp).fillMaxWidth().clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T(title, p.text, 16f, FontWeight.Bold)
            if (text.isNotEmpty()) T(text, p.mute, 13f, maxLines = 12)
            if (progress != null) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(p.acc))
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, androidx.compose.ui.Alignment.End)) {
                if (secondary != null) DlgBtn(secondary, false, onClick = onSecondary)
                if (primary != null) DlgBtn(primary, true, onClick = onPrimary)
            }
        }
    }
}

/** Dialog pembaruan aplikasi: dipasang di akar aplikasi supaya muncul di layar mana pun. */
@Composable
fun UpdateHost() {
    val ctx = LocalContext.current
    val tick = rememberStoreTick()
    val st = remember(tick.value) { Updater.state }
    val hidden = remember(tick.value) { Updater.hidden }
    val cur = remember { Updater.current(ctx) }

    when (st) {
        is UState.Idle -> { }
        is UState.Checking -> UpDialog("Memeriksa pembaruan", "Menghubungi GitHub…", null, null, { }, "Tutup") { Updater.dismiss() }
        is UState.Latest -> UpDialog("Sudah versi terbaru", "Versi saat ini v$cur.", null, null, { }, "OK") { Updater.dismiss() }
        is UState.Found -> UpDialog(
            "Pembaruan tersedia", "v$cur → v" + st.r.version + (if (st.r.notes.isNotBlank()) "\n\n" + st.r.notes.trim().take(600) else ""),
            null, "Perbarui", { Updater.download(ctx, st.r) }, "Nanti", { Updater.dismiss() },
        )
        is UState.Downloading -> if (!hidden) {
            val frac = if (st.total > 0L) st.done.toFloat() / st.total.toFloat() else 0f
            UpDialog(
                "Mengunduh pembaruan v" + st.r.version,
                (if (st.total > 0L) (frac * 100).toInt().toString() + "% · " + Fmt.size(st.done) + " / " + Fmt.size(st.total) else Fmt.size(st.done)),
                frac, "Sembunyikan", { Updater.hide() }, "Batal", { Updater.cancelDownload() },
            )
        }
        is UState.Ready -> {
            val busy = Store.items.any { it.st == St.RUNNING || it.st == St.QUEUED }
            UpDialog(
                "Pembaruan v" + st.r.version + " siap dipasang",
                if (busy) "Ada unduhan yang masih berjalan; pemasangan akan menghentikannya (bisa dilanjutkan setelah itu)." else "Ketuk Pasang, lalu ikuti layar pemasang Android.",
                null, "Pasang", { Updater.install(ctx, st.file) }, "Nanti", { Updater.dismiss() },
            )
        }
        is UState.Failed -> UpDialog("Pembaruan gagal", st.msg, null, "Coba lagi", { Updater.check(ctx, true) }, "Tutup", { Updater.dismiss() })
    }
}
