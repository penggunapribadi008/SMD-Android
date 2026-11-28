package app.sdm.android

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Hasil pemeriksaan tautan: file langsung, situs video, halaman web, atau galat. */
sealed class Pr {
    object Idle : Pr()
    object Loading : Pr()
    object Page : Pr()
    class Ok(val m: Meta) : Pr()
    class Video(val host: String) : Pr()
    class Err(val msg: String) : Pr()
}

/** Hanya video yang butuh pilihan Video/Audio + kualitas; file (apk, dokumen, suara, dll.) otomatis. */
fun Pr.isVideoLike(): Boolean = this is Pr.Video || this is Pr.Page

@Composable
fun rememberProbe(link: String?, debounce: Boolean): Pr {
    var pr by remember { mutableStateOf<Pr>(Pr.Idle) }
    LaunchedEffect(link) {
        if (link == null) { pr = Pr.Idle; return@LaunchedEffect }
        if (Dl.isMediaUrl(link)) { pr = Pr.Video(Dl.host(link)); return@LaunchedEffect }
        if (debounce) delay(500)
        pr = Pr.Loading
        pr = withContext(Dispatchers.IO) {
            try { Pr.Ok(Probe.run(link)) }
            catch (e: NotFileException) { Pr.Page }
            catch (e: Exception) { Pr.Err(Errors.friendly(e)) }
        }
    }
    return pr
}

@Composable
fun InfoCard(state: Pr, name: String) {
    val p = LocalPal.current
    val ft = if (state.isVideoLike()) Pair("t-video", 0xFFEC4899L) else Fmt.fileType(name)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(p.fld).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(ft.first, Color(ft.second), 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            when (state) {
                is Pr.Idle -> {
                    T("Belum ada tautan", p.mute, 13.5f, FontWeight.SemiBold, 1)
                    T("Tempel link http(s) di atas.", p.mute, 11.5f)
                }
                is Pr.Loading -> {
                    T(name, p.text, 13.5f, FontWeight.SemiBold, 1)
                    T("Memeriksa tautan…", p.mute, 11.5f)
                }
                is Pr.Ok -> {
                    T(state.m.name, p.text, 13.5f, FontWeight.SemiBold, 2)
                    T(Fmt.size(state.m.size) + " · " + Fmt.typeLabel(state.m.name) + (if (state.m.ranges) " · multi-koneksi" else ""), p.mute, 11.5f, maxLines = 1)
                    T("Disimpan di Download/SDM/" + Storage.folderOf(Fmt.category(state.m.name)), p.mute, 11.5f, maxLines = 1)
                }
                is Pr.Video -> {
                    T("Video dari " + state.host, p.text, 13.5f, FontWeight.SemiBold, 1)
                    T("Pilih Video atau Audio di bawah.", p.mute, 11.5f)
                }
                is Pr.Page -> {
                    T("Halaman web", p.text, 13.5f, FontWeight.SemiBold, 1)
                    T("Videonya dicari otomatis. Kalau tidak ketemu, buka di Browser SDM.", p.mute, 11.5f)
                }
                is Pr.Err -> {
                    T(name, p.text, 13.5f, FontWeight.SemiBold, 1)
                    T(state.msg, p.err, 11.5f, maxLines = 3)
                    T("Tetap bisa dicoba dengan tombol Unduh.", p.mute, 11.5f)
                }
            }
        }
    }
}

val ABRS = listOf(128, 192, 256, 320)
val HEIGHTS = listOf(720, 1080, 0)

/** Pilihan khusus video: Video/Audio, kualitas video (resolusi) atau kualitas audio (bitrate). */
@Composable
fun MediaChoice(
    audio: Boolean, onAudio: (Boolean) -> Unit,
    height: Int, onHeight: (Int) -> Unit,
    abr: Int, onAbr: (Int) -> Unit,
) {
    val p = LocalPal.current
    T("Jenis", p.mute, 11f, FontWeight.SemiBold)
    SegRow(listOf("Video", "Audio"), if (audio) 1 else 0) { onAudio(it == 1) }
    if (audio) {
        T("Kualitas audio (bitrate)", p.mute, 11f, FontWeight.SemiBold)
        SegRow(ABRS.map { "$it kbps" }, ABRS.indexOf(abr).coerceAtLeast(0)) { onAbr(ABRS[it]) }
        T("Hasil MP3. Bitrate tertinggi tetap dibatasi kualitas asli dari situsnya.", p.mute, 11f)
    } else {
        T("Kualitas video", p.mute, 11f, FontWeight.SemiBold)
        SegRow(listOf("720p", "1080p", "Maks"), HEIGHTS.indexOf(height).coerceAtLeast(0)) { onHeight(HEIGHTS[it]) }
    }
}

@Composable
fun BrowseLink(onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.height(38.dp).clickable(onClick = onClick).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Ico("globe", p.acc, 16.dp)
        Spacer(Modifier.width(6.dp))
        T("Buka di Browser SDM", p.acc, 12.5f, FontWeight.SemiBold, 1)
    }
}
