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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
fun DlgBtn(label: String, primary: Boolean, danger: Boolean = false, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(4.dp)
    val bg = if (!primary) p.side else if (danger) p.err else p.acc
    val fg = if (!primary) p.text else if (danger) Color.White else p.onAcc
    Box(
        modifier.height(38.dp).clip(shape).background(bg).border(BorderStroke(1.dp, if (primary) bg else p.line), shape)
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

/** Dialog "Unduhan baru": tempel tautan; jenis otomatis. Pilihan Video/Audio + kualitas hanya muncul bila tautan berisi video. */
@Composable
fun NewDialog(initial: String, onDismiss: () -> Unit, onStart: (String, Kind, Mode, Int, Int, String, android.graphics.Bitmap?) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var url by remember { mutableStateOf(initial) }
    var audio by remember { mutableStateOf(Prefs.mode == Mode.AUDIO) }
    var height by remember { mutableStateOf(Prefs.height) }
    var abr by remember { mutableStateOf(Prefs.abr) }
    val link = Dl.extract(url)
    val state = rememberProbe(link, true)
    val pv = rememberPreview(link, state, "")
    var edited by remember { mutableStateOf<String?>(null) }
    val shown = edited ?: defaultName(state, pv.data, link)
    val shape = RoundedCornerShape(6.dp)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth().heightIn(max = 640.dp).clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape)
                .verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Unduhan baru", p.text, 16f, FontWeight.Bold)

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

            InfoCard(state, shown, pv.data?.thumb, pv.loading)
            if (link != null) NameField(shown, { edited = it }, nameSuffix(state, audio))

            if (state.isVideoLike()) {
                MediaChoice(audio, { audio = it }, height, { height = it }, abr, { abr = it })
            }

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (link != null && (state is Pr.Page || state is Pr.Err)) {
                    BrowseLink { openBrowserWith(ctx, link); onDismiss() }
                }
                Spacer(Modifier.weight(1f))
                DlgBtn("Batal", false, onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                DlgBtn("Mulai unduh", true, enabled = link != null) {
                    val l = link ?: return@DlgBtn
                    if (state.isVideoLike()) {
                        val mode = if (audio) Mode.AUDIO else Mode.VIDEO
                        Prefs.mode = mode; Prefs.height = height; Prefs.abr = abr
                        onStart(l, Kind.MEDIA, mode, height, abr, customName(edited, state, pv.data), pv.data?.thumb)
                    } else {
                        onStart(l, Kind.AUTO, Prefs.mode, Prefs.height, Prefs.abr, customName(edited, state, pv.data), pv.data?.thumb)
                    }
                }
            }
        }
    }
}
