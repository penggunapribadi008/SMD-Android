package app.sdm.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun DlgBtn(label: String, primary: Boolean, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(4.dp)
    val bg = if (!primary) p.side else if (danger) p.err else p.acc
    val fg = if (!primary) p.text else if (danger) Color.White else p.onAcc
    Box(
        Modifier.height(38.dp).clip(shape).background(bg).border(BorderStroke(1.dp, if (primary) bg else p.line), shape)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (enabled) fg else fg.copy(alpha = 0.5f), 13f, FontWeight.SemiBold, 1) }
}

@Composable
fun ConfirmDialog(
    title: String, text: String, check: String, okText: String, danger: Boolean,
    onConfirm: (Boolean) -> Unit, onDismiss: () -> Unit,
) {
    val p = LocalPal.current
    var checked by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(24.dp).fillMaxWidth().clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T(title, p.text, 16f, FontWeight.Bold)
            if (text.isNotEmpty()) T(text, p.mute, 13f, maxLines = 4)
            if (check.isNotEmpty()) {
                Row(Modifier.clickable { checked = !checked }, verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(20.dp).clip(RoundedCornerShape(3.dp)).background(if (checked) p.acc else Color.Transparent)
                            .border(BorderStroke(1.5.dp, if (checked) p.acc else p.mute), RoundedCornerShape(3.dp)),
                        contentAlignment = Alignment.Center,
                    ) { if (checked) Ico("check", p.onAcc, 14.dp) }
                    Spacer(Modifier.width(8.dp))
                    T(check, p.text, 13f)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DlgBtn("Batal", false, onClick = onDismiss)
                DlgBtn(okText, true, danger) { onConfirm(checked) }
            }
        }
    }
}

private sealed class Pr {
    object Idle : Pr()
    object Loading : Pr()
    object Page : Pr()
    class Ok(val m: Meta) : Pr()
    class Video(val host: String) : Pr()
    class Err(val msg: String) : Pr()
}

/** Dialog "Unduhan baru" (seperti di PC): tempel tautan, lihat nama/ukuran/jenis, pilih format, mulai. */
@Composable
fun NewDialog(initial: String, onDismiss: () -> Unit, onStart: (String, Kind, Mode, Int) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(initial) }
    var pr by remember { mutableStateOf<Pr>(Pr.Idle) }
    var kindSel by remember { mutableStateOf(0) }       // 0 otomatis, 1 file, 2 video, 3 audio
    var height by remember { mutableStateOf(Prefs.height) }
    val link = Dl.extract(url)
    val shape = RoundedCornerShape(6.dp)

    LaunchedEffect(link) {
        if (link == null) { pr = Pr.Idle; return@LaunchedEffect }
        delay(500)
        if (Dl.isMediaUrl(link)) { pr = Pr.Video(Dl.host(link)); return@LaunchedEffect }
        pr = Pr.Loading
        pr = withContext(Dispatchers.IO) {
            try { Pr.Ok(Probe.run(link)) }
            catch (e: NotFileException) { Pr.Page }
            catch (e: Exception) { Pr.Err(Errors.friendly(e)) }
        }
    }

    val state = pr
    val isVideoSite = state is Pr.Video || state is Pr.Page
    val videoMode = kindSel == 2 || (kindSel == 0 && isVideoSite && Prefs.mode == Mode.VIDEO)
    val name = when (state) {
        is Pr.Ok -> state.m.name
        else -> if (link != null) Dl.guessName(link) else ""
    }
    val ft = if (isVideoSite) Pair("t-video", 0xFFEC4899L) else Fmt.fileType(name)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth().clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Unduhan baru", p.text, 16f, FontWeight.Bold)

            // kolom URL
            Row(
                Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(4.dp)).background(p.fld)
                    .border(BorderStroke(1.dp, p.fln), RoundedCornerShape(4.dp)).padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico("link", p.mute, 16.dp)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (url.isEmpty()) T("Tempel tautan unduhan…", p.mute, 13f, maxLines = 1)
                    BasicTextField(
                        value = url, onValueChange = { url = it }, singleLine = true,
                        textStyle = TextStyle(color = p.text, fontSize = 13.sp), cursorBrush = SolidColor(p.acc),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Box(Modifier.height(44.dp).clickable {
                    val c = Dl.readClip(ctx)
                    if (c != null) url = Dl.extract(c) ?: c
                }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { T("Tempel", p.acc, 12.5f, FontWeight.SemiBold, 1) }
            }

            // kartu info file
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(p.fld).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(ft.first, Color(ft.second), 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    when (state) {
                        is Pr.Idle -> { T("Belum ada tautan", p.mute, 13.5f, FontWeight.SemiBold, 1); T("Tempel link http(s) di atas.", p.mute, 11.5f) }
                        is Pr.Loading -> { T(name, p.text, 13.5f, FontWeight.SemiBold, 1); T("Memeriksa tautan…", p.mute, 11.5f) }
                        is Pr.Ok -> {
                            T(state.m.name, p.text, 13.5f, FontWeight.SemiBold, 2)
                            T(Fmt.size(state.m.size) + " · " + Fmt.typeLabel(state.m.name) + (if (state.m.ranges) " · multi-koneksi" else ""), p.mute, 11.5f, maxLines = 1)
                            T("Disimpan di Download/SDM/" + Storage.folderOf(Fmt.category(state.m.name)), p.mute, 11.5f, maxLines = 1)
                        }
                        is Pr.Video -> { T("Situs video: " + state.host, p.text, 13.5f, FontWeight.SemiBold, 1); T("Diunduh lewat yt-dlp (pilih Video/Audio di bawah)", p.mute, 11.5f) }
                        is Pr.Page -> { T("Halaman web", p.text, 13.5f, FontWeight.SemiBold, 1); T("Akan dicari video di dalamnya (yt-dlp)", p.mute, 11.5f) }
                        is Pr.Err -> { T(name, p.text, 13.5f, FontWeight.SemiBold, 1); T(state.msg, p.err, 11.5f, maxLines = 3); T("Tetap bisa dicoba dengan Mulai unduh.", p.mute, 11.5f) }
                    }
                }
            }

            T("Jenis", p.mute, 11f, FontWeight.SemiBold)
            SegRow(listOf("Otomatis", "File", "Video", "Audio MP3"), kindSel) { kindSel = it }
            if (videoMode) {
                T("Kualitas video", p.mute, 11f, FontWeight.SemiBold)
                val hs = listOf(720, 1080, 0)
                SegRow(listOf("720p", "1080p", "Maks"), hs.indexOf(height).coerceAtLeast(0)) { height = hs[it] }
            }

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DlgBtn("Batal", false, onClick = onDismiss)
                DlgBtn("Mulai unduh", true, enabled = link != null) {
                    val l = link ?: return@DlgBtn
                    val auto = if (isVideoSite) Kind.MEDIA else Kind.AUTO
                    when (kindSel) {
                        1 -> onStart(l, Kind.FILE, Mode.VIDEO, height)
                        2 -> onStart(l, Kind.MEDIA, Mode.VIDEO, height)
                        3 -> onStart(l, Kind.MEDIA, Mode.AUDIO, height)
                        else -> onStart(l, auto, Prefs.mode, height)
                    }
                }
            }
        }
    }
}
