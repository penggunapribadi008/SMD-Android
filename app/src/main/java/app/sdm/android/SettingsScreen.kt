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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Bagian pengaturan: judul kecil di atas, lalu kartu berisi baris-baris yang dipisah garis tipis. */
@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, start = 16.dp, end = 16.dp)) {
        T(title.uppercase(), p.mute, 11f, FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(p.card).border(BorderStroke(1.dp, p.line), RoundedCornerShape(6.dp))) {
            content()
        }
    }
}

@Composable
private fun Sep() {
    val p = LocalPal.current
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(1.dp).background(p.line))
}

/** Teks kiri: judul + keterangan singkat. */
@Composable
private fun RowText(title: String, sub: String?, modifier: Modifier) {
    val p = LocalPal.current
    Column(modifier) {
        T(title, p.text, 14f)
        if (!sub.isNullOrEmpty()) T(sub, p.mute, 11.5f)
    }
}

/** Satu pilihan dari daftar: nilai sekarang di kanan, ketuk untuk memilih lewat menu. */
@Composable
private fun ChoiceRow(title: String, sub: String?, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { open = true }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, sub, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(options.getOrElse(selected) { "" }, p.mute, 13f, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                Ico("chev", p.mute, 12.dp)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(p.card)) {
                options.forEachIndexed { i, label ->
                    DropdownMenuItem(
                        text = { T(label, if (i == selected) p.acc else p.text, 13.5f, if (i == selected) FontWeight.SemiBold else null) },
                        onClick = { open = false; onSelect(i) },
                        trailingIcon = { if (i == selected) Ico("check", p.acc, 14.dp) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { onChange(!on) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, sub, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        // saklar bergaya PC: trek persegi bulat, aksen = warna tinta
        Box(
            Modifier.width(42.dp).height(24.dp).clip(RoundedCornerShape(12.dp)).background(if (on) p.acc else p.line),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(Modifier.padding(3.dp).size(18.dp).clip(RoundedCornerShape(9.dp)).background(if (on) p.onAcc else p.mute))
        }
    }
}

@Composable
private fun ActionRow(title: String, sub: String?, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(title, sub, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.height(34.dp).clip(shape).background(p.side).border(BorderStroke(1.dp, p.line), shape)
                .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { T(label, if (enabled) p.text else p.mute, 12.5f, FontWeight.SemiBold, 1) }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(title, p.text, 14f, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        T(value, p.mute, 13f, maxLines = 2)
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var engine by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val tick = rememberStoreTick()
    val rev = tick.value   // supaya pilihan & hasil pemeriksaan ikut segar
    val checkedText = if (rev >= 0 && Prefs.lastCheck > 0L) Fmt.dateTime(Prefs.lastCheck) + (if (Prefs.lastCheckNote.isNotEmpty()) " · " + Prefs.lastCheckNote else "")
        else if (Prefs.lastCheckNote.isNotEmpty()) Prefs.lastCheckNote else "Belum pernah"

    val conns = listOf(1, 2, 4, 8)
    val pars = listOf(1, 2, 3)
    val limits = listOf(0, 512, 1024, 2048, 5120)
    val version = remember { Updater.current(ctx) }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn("back", onBack, 40.dp)
            Spacer(Modifier.width(6.dp))
            T("Pengaturan", p.text, 20f, FontWeight.SemiBold, 1)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
            Section("Tampilan") {
                ChoiceRow("Tema", null, listOf("Ikut sistem", "Terang", "Gelap"), Prefs.theme.coerceIn(0, 2)) { Prefs.theme = it }
            }
            Section("Unduhan") {
                ChoiceRow("Koneksi per file", "Lebih banyak = lebih cepat di server yang mendukung",
                    conns.map { "$it koneksi" }, conns.indexOf(Prefs.connections).coerceAtLeast(0)) { Prefs.connections = conns[it] }
                Sep()
                ChoiceRow("Unduhan bersamaan", "Berlaku saat unduhan berikutnya dimulai",
                    pars.map { "$it file" }, pars.indexOf(Prefs.parallel).coerceAtLeast(0)) { Prefs.parallel = pars[it] }
                Sep()
                ChoiceRow("Batas kecepatan", null,
                    limits.map { if (it == 0) "Tanpa batas" else if (it >= 1024) (it / 1024).toString() + " MB/s" else "$it KB/s" },
                    limits.indexOf(Prefs.limitKB).coerceAtLeast(0)) { Prefs.limitKB = limits[it] }
            }
            Section("Video & audio") {
                ChoiceRow("Jenis bawaan", "Untuk Bagikan tanpa bertanya & tombol cepat",
                    listOf("Video", "Audio"), if (Prefs.mode == Mode.AUDIO) 1 else 0) { Prefs.mode = if (it == 1) Mode.AUDIO else Mode.VIDEO }
                Sep()
                ChoiceRow("Kualitas video", null, listOf("720p", "1080p", "Maks"), HEIGHTS.indexOf(Prefs.height).coerceAtLeast(0)) { Prefs.height = HEIGHTS[it] }
                Sep()
                ChoiceRow("Kualitas audio (bitrate)", null, ABRS.map { "$it kbps" }, ABRS.indexOf(Prefs.abr).coerceAtLeast(0)) { Prefs.abr = ABRS[it] }
                Sep()
                ActionRow(
                    "Mesin video (yt-dlp)",
                    if (engine.isNotBlank()) engine else "Diperbarui otomatis tiap 12 jam saat mengunduh video",
                    if (busy) "Memperbarui…" else "Perbarui", enabled = !busy,
                ) {
                    busy = true
                    engine = "Memperbarui…"
                    scope.launch {
                        engine = withContext(Dispatchers.IO) { Downloader.update(ctx) }
                        busy = false
                    }
                }
            }
            Section("Bagikan") {
                SwitchRow("Tanya jenis & kualitas", "Saat Bagikan ke SDM, tampilkan pilihan sebelum mengunduh", Prefs.askShare) { Prefs.askShare = it }
            }
            Section("Pembaruan") {
                SwitchRow("Perbarui otomatis", "Periksa setiap aplikasi dibuka; unduh dan pasang bila ada versi baru", Prefs.autoUpdate) { Prefs.autoUpdate = it }
                Sep()
                InfoRow("Versi saat ini", "v$version")
                Sep()
                ActionRow("Periksa pembaruan", "Terakhir: $checkedText", "Periksa") { Updater.check(ctx, true) }
            }
            Section("Penyimpanan") {
                ActionRow("Folder unduhan", "Download/SDM/<Kategori>", "Buka") { openFolder(ctx) }
                Sep()
                ActionRow(
                    "Bersihkan daftar",
                    Store.items.count { it.st == St.DONE || it.st == St.FAILED }.toString() + " item selesai/gagal (file tidak dihapus)",
                    "Bersihkan",
                ) { Store.clearFinished() }
            }
            Section("Tentang") {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painter = painterResource(R.drawable.logo), contentDescription = null, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        T("Smart Download Manager", p.text, 15f, FontWeight.SemiBold, 1)
                        T("Android · v$version", p.mute, 12f, maxLines = 1)
                        T("Satu aplikasi dengan versi Windows.", p.mute, 11.5f)
                    }
                }
            }
        }
    }
}
