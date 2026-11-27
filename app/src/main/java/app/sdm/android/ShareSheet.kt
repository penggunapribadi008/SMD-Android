package app.sdm.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Modal yang muncul saat Bagikan → "Unduh via SDM" (dan tombol cepat clipboard):
 * pilih Video / Audio MP3 / File dan kualitas sebelum mengunduh.
 */
@Composable
fun ShareSheet(url: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val isMedia = remember(url) { Dl.isMediaUrl(url) }
    // 0 Otomatis, 1 Video, 2 Audio MP3, 3 File
    var kindSel by remember { mutableStateOf(if (isMedia) (if (Prefs.mode == Mode.AUDIO) 2 else 1) else 0) }
    var height by remember { mutableStateOf(Prefs.height) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val none = remember { MutableInteractionSource() }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val showQuality = kindSel == 0 || kindSel == 1
    val hs = listOf(720, 1080, 0)

    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(interactionSource = none, indication = null, onClick = onClose)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(p.card)
                .clickable(interactionSource = none, indication = null, onClick = { })
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Unduh via SDM", p.text, 16f, FontWeight.Bold)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(p.fld)
                    .border(BorderStroke(1.dp, p.fln), RoundedCornerShape(4.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico(if (isMedia) "t-video" else "link", if (isMedia) Color(0xFFEC4899) else p.mute, 28.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    T(Dl.host(url), p.text, 13.5f, FontWeight.SemiBold, 1)
                    T(url, p.mute, 11.5f, maxLines = 2)
                }
            }

            T("Jenis", p.mute, 11f, FontWeight.SemiBold)
            SegRow(listOf("Otomatis", "Video", "Audio MP3", "File"), kindSel) { kindSel = it }
            if (showQuality) {
                T("Kualitas video", p.mute, 11f, FontWeight.SemiBold)
                SegRow(listOf("720p", "1080p", "Maks"), hs.indexOf(height).coerceAtLeast(0)) { height = hs[it] }
            }
            if (!isMedia && kindSel == 0) {
                T("Otomatis: file langsung diunduh apa adanya; halaman web dicari videonya.", p.mute, 11.5f)
            }

            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.height(38.dp).clickable {
                    openBrowserWith(ctx, url)
                    onClose()
                }.padding(end = 12.dp), contentAlignment = Alignment.CenterStart) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ico("globe", p.acc, 16.dp)
                        Spacer(Modifier.width(6.dp))
                        T("Cari video di halaman", p.acc, 12.5f, FontWeight.SemiBold, 1)
                    }
                }
                Spacer(Modifier.weight(1f))
                DlgBtn("Batal", false, onClick = onClose)
                Spacer(Modifier.width(8.dp))
                DlgBtn("Unduh", true) {
                    val kind: Kind
                    val mode: Mode
                    when (kindSel) {
                        1 -> { kind = Kind.MEDIA; mode = Mode.VIDEO }
                        2 -> { kind = Kind.MEDIA; mode = Mode.AUDIO }
                        3 -> { kind = Kind.FILE; mode = Prefs.mode }
                        else -> { kind = if (isMedia) Kind.MEDIA else Kind.AUTO; mode = Prefs.mode }
                    }
                    if (kindSel == 1 || kindSel == 2) Prefs.mode = mode
                    if (showQuality) Prefs.height = height
                    Dl.add(ctx, url, kind, mode, height)
                    Toast.makeText(ctx, "Unduhan dimulai (SDM)", Toast.LENGTH_SHORT).show()
                    onClose()
                }
            }
        }
    }
}

/** Buka browser SDM (di aplikasi utama) pada halaman tertentu. */
fun openBrowserWith(ctx: Context, url: String) {
    val i = Intent(ctx, MainActivity::class.java)
        .putExtra(MainActivity.EXTRA_BROWSE, url)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    ctx.startActivity(i)
}
