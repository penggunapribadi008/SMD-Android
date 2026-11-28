package app.sdm.android

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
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

/** Gambar pratinjau mengikuti bentuk aslinya: video potret tetap potret, lanskap tetap lanskap. maxSide = sisi terpanjang. */
@Composable
fun ThumbBox(img: ImageBitmap, maxSide: Dp, badge: Boolean, modifier: Modifier = Modifier) {
    val ar = (img.width.toFloat() / img.height.toFloat()).coerceIn(0.5f, 2f)
    val w = if (ar >= 1f) maxSide else maxSide * ar
    val h = if (ar >= 1f) maxSide / ar else maxSide
    Box(modifier.size(width = w, height = h).clip(RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
        Image(bitmap = img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (badge) {
            val bs = if (maxSide.value <= 72f) 20.dp else 28.dp
            Box(Modifier.size(bs).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Ico("play", Color.White, bs / 2)
            }
        }
    }
}

class PreviewState(val loading: Boolean, val data: Preview?)

/** Muat pratinjau (sampul + judul) sesuai jenis tautan: situs video (yt-dlp), halaman web (og:image), atau file video langsung. */
@Composable
fun rememberPreview(link: String?, state: Pr, ref: String): PreviewState {
    val ctx = LocalContext.current
    var res by remember { mutableStateOf(PreviewState(false, null)) }
    val key = when (state) {
        is Pr.Video -> "v"
        is Pr.Page -> "p"
        is Pr.Ok -> if (Fmt.category(state.m.name) == "video") "f" else "x"
        else -> "x"
    }
    val st = state
    LaunchedEffect(link, key) {
        if (link == null || key == "x") { res = PreviewState(false, null); return@LaunchedEffect }
        res = PreviewState(true, null)
        val d = withContext(Dispatchers.IO) {
            when (key) {
                "v" -> Previews.forMedia(ctx, link, ref)
                "p" -> Previews.forPage(link, ref)
                else -> Previews.forVideoFile(if (st is Pr.Ok) st.m.url else link, ref)
            }
        }
        res = PreviewState(false, d)
    }
    return res
}

/** Nama yang ditampilkan di kolom "Nama file" bila pengguna belum mengubahnya. */
fun defaultName(state: Pr, pv: Preview?, link: String?): String = when {
    state is Pr.Ok -> state.m.name
    state.isVideoLike() && pv != null && pv.title.isNotBlank() -> Fmt.sanitize(pv.title).take(100)
    link != null -> Dl.guessName(link)
    else -> ""
}

/** Nama yang dikirim ke unduhan: pilihan pengguna; atau judul video; kosong = nama dari server. */
fun customName(edited: String?, state: Pr, pv: Preview?): String {
    if (edited != null) return edited.trim()
    return if (state.isVideoLike() && pv != null && pv.title.isNotBlank()) Fmt.sanitize(pv.title).take(100) else ""
}

fun nameSuffix(state: Pr, audio: Boolean): String = if (state.isVideoLike()) (if (audio) ".mp3" else ".mp4") else ""

@Composable
fun NameField(value: String, onChange: (String) -> Unit, suffix: String) {
    val p = LocalPal.current
    T("Nama file", p.mute, 11f, FontWeight.SemiBold)
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(4.dp)).background(p.fld)
            .border(BorderStroke(1.dp, p.fln), RoundedCornerShape(4.dp)).padding(start = 10.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) T("Nama file", p.mute, 13f, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = p.text, fontSize = 13.sp), cursorBrush = SolidColor(p.acc),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (suffix.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            T(suffix, p.mute, 13f, maxLines = 1)
        }
    }
}

/** Baris pratinjau generik (dipakai Browser SDM): gambar atau ikon + dua baris teks. */
@Composable
fun PreviewRow(thumb: Bitmap?, loading: Boolean, line1: String, line2: String) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(p.fld).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumb != null) {
            val img = remember(thumb) { thumb.asImageBitmap() }
            ThumbBox(img, 88.dp, true)
        } else {
            Ico("t-video", Color(0xFFEC4899), 40.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(line1, p.text, 13.5f, FontWeight.SemiBold, 2)
            T(line2, p.mute, 11.5f, maxLines = 1)
            if (loading) T("Memuat pratinjau…", p.mute, 11f)
        }
    }
}

@Composable
fun InfoCard(state: Pr, name: String, thumb: Bitmap?, loadingPreview: Boolean) {
    val p = LocalPal.current
    val ft = if (state.isVideoLike()) Pair("t-video", 0xFFEC4899L) else Fmt.fileType(name)
    val videoish = state.isVideoLike() || Fmt.category(name) == "video"
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(p.fld).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumb != null) {
            val img = remember(thumb) { thumb.asImageBitmap() }
            ThumbBox(img, 88.dp, videoish)
        } else {
            Ico(ft.first, Color(ft.second), 40.dp)
        }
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
                    T(Fmt.size(state.m.size) + " · " + Fmt.typeLabel(state.m.name) + (if (state.m.ranges) " · multi-koneksi" else ""), p.text, 13.5f, FontWeight.SemiBold, 1)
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
                    T(state.msg, p.err, 11.5f, maxLines = 3)
                    T("Tetap bisa dicoba dengan tombol Unduh.", p.mute, 11.5f)
                }
            }
            if (loadingPreview) T("Memuat pratinjau…", p.mute, 11f)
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
