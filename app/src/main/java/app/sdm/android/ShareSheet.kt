package app.sdm.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
 * Modal saat Bagikan → SDM (dan tombol cepat clipboard). Video (TikTok/Reels/Shorts, dll.):
 * pilih Video atau Audio + kualitas. File biasa (apk, dokumen, suara, dll.): langsung otomatis.
 */
@Composable
fun ShareSheet(url: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val state = rememberProbe(url, false)
    var audio by remember { mutableStateOf(Prefs.mode == Mode.AUDIO) }
    var height by remember { mutableStateOf(Prefs.height) }
    var abr by remember { mutableStateOf(Prefs.abr) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val none = remember { MutableInteractionSource() }
    val pv = rememberPreview(url, state, "")
    var edited by remember { mutableStateOf<String?>(null) }
    val shown = edited ?: defaultName(state, pv.data, url)

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(interactionSource = none, indication = null, onClick = onClose)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 640.dp)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)).background(p.card)
                .clickable(interactionSource = none, indication = null, onClick = { })
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Unduh via Smart Download Manager", p.text, 16f, FontWeight.Bold)
            UpdateCard()
            T(url, p.mute, 11.5f, maxLines = 2)
            InfoCard(state, shown, pv.data?.thumb, pv.loading)
            NameField(shown, { edited = it }, nameSuffix(state, audio))
            if (state.isVideoLike()) {
                MediaChoice(audio, { audio = it }, height, { height = it }, abr, { abr = it })
            }

            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state is Pr.Page || state is Pr.Err) {
                    BrowseLink { openBrowserWith(ctx, url); onClose() }
                }
                Spacer(Modifier.weight(1f))
                DlgBtn("Batal", false, onClick = onClose)
                Spacer(Modifier.width(8.dp))
                DlgBtn("Unduh", true) {
                    if (state.isVideoLike()) {
                        val mode = if (audio) Mode.AUDIO else Mode.VIDEO
                        Prefs.mode = mode; Prefs.height = height; Prefs.abr = abr
                        Dl.add(ctx, url, Kind.MEDIA, mode, height, "", abr, "", customName(edited, state, pv.data), pv.data?.thumb)
                    } else {
                        Dl.add(ctx, url, Kind.AUTO, Prefs.mode, Prefs.height, "", Prefs.abr, "", customName(edited, state, pv.data), pv.data?.thumb)
                    }
                    Toast.makeText(ctx, "Unduhan dimulai", Toast.LENGTH_SHORT).show()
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
