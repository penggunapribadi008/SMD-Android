package app.sdm.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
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
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                if (secondary != null) DlgBtn(secondary, false, onClick = onSecondary)
                if (primary != null) DlgBtn(primary, true, onClick = onPrimary)
            }
        }
    }
}

/** Tiga pilihan saat ada pembaruan: Update (utama), Abaikan versi ini, atau Ingatkan nanti (24 jam). */
@Composable
fun UpdateChoices(r: Release) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DlgBtn("Update", true, modifier = Modifier.fillMaxWidth()) { Updater.download(ctx, r) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DlgBtn("Abaikan", false, modifier = Modifier.weight(1f)) { Updater.skip(r.version) }
            DlgBtn("Ingatkan nanti", false, modifier = Modifier.weight(1f)) { Updater.remindLater() }
        }
    }
}

/** Kartu pembaruan kecil di dalam modal Bagikan: pengguna memilih tanpa harus membuka aplikasi. */
@Composable
fun UpdateCard() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val tick = rememberStoreTick()
    val st = remember(tick.value) { Updater.state }
    val shape = RoundedCornerShape(4.dp)
    if (!(st is UState.Found || st is UState.Downloading || st is UState.Ready)) return
    Column(
        Modifier.fillMaxWidth().clip(shape).background(p.fld).border(BorderStroke(1.dp, p.acc), shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (st) {
            is UState.Found -> {
                T("Pembaruan tersedia: v" + st.r.version, p.text, 13.5f, FontWeight.SemiBold)
                if (st.r.notes.isNotBlank()) T(st.r.notes.trim().take(160), p.mute, 11.5f, maxLines = 3)
                UpdateChoices(st.r)
            }
            is UState.Downloading -> {
                val frac = if (st.total > 0L) st.done.toFloat() / st.total.toFloat() else 0f
                T("Mengunduh pembaruan v" + st.r.version + (if (st.total > 0L) " · " + (frac * 100).toInt() + "%" else ""), p.text, 13f, FontWeight.SemiBold)
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0f, 1f)).background(p.acc))
                }
            }
            is UState.Ready -> {
                T("Pembaruan v" + st.r.version + " siap dipasang", p.text, 13.5f, FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    DlgBtn("Nanti", false) { Updater.dismiss() }
                    DlgBtn("Pasang", true) { Updater.install(ctx, st.file) }
                }
            }
            else -> { }
        }
    }
}

/** Dialog pembaruan aplikasi: dipasang di akar aplikasi supaya muncul di layar mana pun. */
@Composable
fun UpdateHost() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val tick = rememberStoreTick()
    val st = remember(tick.value) { Updater.state }
    val hidden = remember(tick.value) { Updater.hidden }
    val cur = remember { Updater.current(ctx) }

    when (st) {
        is UState.Idle -> { }
        is UState.Checking -> UpDialog("Memeriksa pembaruan", "Menghubungi GitHub…", null, null, { }, "Tutup") { Updater.dismiss() }
        is UState.Latest -> UpDialog("Sudah versi terbaru", "Versi saat ini v$cur.", null, null, { }, "OK") { Updater.dismiss() }
        is UState.Found -> {
            val shape = RoundedCornerShape(6.dp)
            Dialog(onDismissRequest = { Updater.remindLater() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(
                    Modifier.padding(24.dp).fillMaxWidth().clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape).padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    T("Pembaruan tersedia", p.text, 16f, FontWeight.Bold)
                    T("v$cur → v" + st.r.version + (if (st.r.notes.isNotBlank()) "\n\n" + st.r.notes.trim().take(600) else ""), p.mute, 13f, maxLines = 12)
                    UpdateChoices(st.r)
                }
            }
        }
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
