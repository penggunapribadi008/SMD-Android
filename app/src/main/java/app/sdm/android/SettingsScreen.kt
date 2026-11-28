package app.sdm.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(top = 18.dp)) {
        T(title.uppercase(), p.mute, 11f, FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        Column(
            Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(p.card)
                .border(BorderStroke(1.dp, p.line), RoundedCornerShape(6.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

@Composable
private fun Label(text: String) {
    val p = LocalPal.current
    T(text, p.text, 13f, FontWeight.SemiBold)
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var engine by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val tick = rememberStoreTick()
    val rev = tick.value   // supaya pilihan ikut segar

    val conns = listOf(1, 2, 4, 8)
    val pars = listOf(1, 2, 3)
    val limits = listOf(0, 512, 1024, 2048, 5120)
    val heights = listOf(720, 1080, 0)
    val version = remember {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn("back", onBack, 40.dp)
            Spacer(Modifier.width(6.dp))
            T("Pengaturan", p.text, 20f, FontWeight.SemiBold, 1)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Group("Umum") {
                Label("Tema")
                SegRow(listOf("Ikut sistem", "Terang", "Gelap"), Prefs.theme.coerceIn(0, 2)) { Prefs.theme = it }
            }
            Group("Unduhan") {
                Label("Koneksi per file")
                SegRow(conns.map { it.toString() }, conns.indexOf(Prefs.connections).coerceAtLeast(0)) { Prefs.connections = conns[it] }
                Label("Unduhan bersamaan (berlaku saat unduhan berikutnya dimulai)")
                SegRow(pars.map { it.toString() }, pars.indexOf(Prefs.parallel).coerceAtLeast(0)) { Prefs.parallel = pars[it] }
                Label("Batas kecepatan")
                SegRow(
                    limits.map { if (it == 0) "Tanpa batas" else if (it >= 1024) (it / 1024).toString() + " MB/s" else it.toString() + " KB/s" },
                    limits.indexOf(Prefs.limitKB).coerceAtLeast(0),
                ) { Prefs.limitKB = limits[it] }
            }
            Group("Video & audio") {
                Label("Saat Bagikan → Unduh via SDM")
                SegRow(listOf("Tanya jenis & kualitas", "Langsung unduh"), if (Prefs.askShare) 0 else 1) { Prefs.askShare = it == 0 }
                Label("Jenis bawaan")
                SegRow(listOf("Video", "Audio"), if (Prefs.mode == Mode.AUDIO) 1 else 0) { Prefs.mode = if (it == 1) Mode.AUDIO else Mode.VIDEO }
                Label("Bitrate audio bawaan")
                SegRow(ABRS.map { "$it kbps" }, ABRS.indexOf(Prefs.abr).coerceAtLeast(0)) { Prefs.abr = ABRS[it] }
                Label("Kualitas video bawaan")
                SegRow(listOf("720p", "1080p", "Maks"), heights.indexOf(Prefs.height).coerceAtLeast(0)) { Prefs.height = heights[it] }
                Label("Mesin video (yt-dlp)")
                T("Diperbarui otomatis tiap 12 jam saat mengunduh video. Bila situs gagal, perbarui manual.", p.mute, 12f)
                Row {
                    DlgBtn(if (busy) "Memperbarui…" else "Perbarui mesin unduh", false, enabled = !busy) {
                        busy = true
                        engine = "Memperbarui…"
                        scope.launch {
                            engine = withContext(Dispatchers.IO) { Downloader.update(ctx) }
                            busy = false
                        }
                    }
                }
                if (engine.isNotBlank()) T(engine, p.mute, 12f)
            }
            Group("Folder") {
                T("Download/SDM/<Kategori>  (Compressed, Program, Video, Music, Document)", p.text, 13f)
                Row { DlgBtn("Buka folder unduhan", false) { openFolder(ctx) } }
            }
            Group("Daftar") {
                Row {
                    DlgBtn("Bersihkan daftar selesai & gagal", false) {
                        Store.clearFinished()
                    }
                }
                T(Store.items.count { it.st == St.DONE || it.st == St.FAILED }.toString() + " item selesai/gagal di daftar (file tidak dihapus).", p.mute, 12f)
            }
            Group("Pembaruan") {
                T("Versi saat ini: v$version", p.text, 13f, FontWeight.SemiBold)
                Label("Perbarui otomatis")
                SegRow(listOf("Ya", "Tidak"), if (Prefs.autoUpdate) 0 else 1) { Prefs.autoUpdate = it == 0 }
                Row { DlgBtn("Periksa pembaruan", false) { Updater.check(ctx, true) } }
                T("Mengambil rilis terbaru dari GitHub. Pemasangan tetap meminta persetujuanmu di layar Android.", p.mute, 12f)
            }
            Group("Tentang") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        T("Smart Download Manager", p.text, 15f, FontWeight.SemiBold, 1)
                        T("Android · versi " + version, p.mute, 12f, maxLines = 1)
                    }
                }
                T("Satu aplikasi dengan versi Windows. github.com/penggunapribadi008/Smart-Download-Manager", p.mute, 12f)
            }
        }
    }
}
