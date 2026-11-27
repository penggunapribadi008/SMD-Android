package app.sdm.android

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF1B1B1B)
private val Bg = Color(0xFFF6F5F3)
private val Line = Color(0xFFD9D7D2)
private val Muted = Color(0xFF6B6963)
private val Orange = Color(0xFFE8590C)
private val R = RoundedCornerShape(4.dp)

class MainActivity : ComponentActivity() {
    private val tick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Ink, onPrimary = Color.White, background = Bg, surface = Bg,
                    onSurface = Ink, outline = Line,
                )
            ) { Home(tick.intValue) }
        }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
    }
}

@Composable
private fun Home(tick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by Store.items.collectAsState()
    var input by remember { mutableStateOf("") }
    var clip by remember { mutableStateOf<String?>(null) }
    var engine by remember { mutableStateOf("") }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // Clipboard baru bisa dibaca setelah jendela fokus: tunggu sebentar.
    LaunchedEffect(tick) {
        delay(450)
        val t = Dl.readClip(ctx)
        clip = if (t != null && Dl.extract(t) != null && t != Prefs.lastClip) t else null
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
        Text("Smart Download Manager", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("Bagikan link ke “Unduh via SDM”, atau tempel di sini.", color = Muted, fontSize = 12.sp)

        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, singleLine = true, shape = R,
                placeholder = { Text("Tempel link…") }, modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    if (Dl.enqueue(ctx, input)) input = ""
                    else Toast.makeText(ctx, "Link tidak ditemukan", Toast.LENGTH_SHORT).show()
                },
                shape = R, modifier = Modifier.height(56.dp),
            ) { Text("Unduh") }
        }

        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Seg("Video", Prefs.mode == Mode.VIDEO) { Prefs.chooseMode(Mode.VIDEO) }
            Seg("Audio MP3", Prefs.mode == Mode.AUDIO) { Prefs.chooseMode(Mode.AUDIO) }
            if (Prefs.mode == Mode.VIDEO) {
                Seg("720p", Prefs.height == 720) { Prefs.chooseHeight(720) }
                Seg("1080p", Prefs.height == 1080) { Prefs.chooseHeight(1080) }
                Seg("Maks", Prefs.height == 0) { Prefs.chooseHeight(0) }
            }
        }

        clip?.let { c ->
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).border(1.dp, Line, R).padding(start = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Link di clipboard: " + (Dl.extract(c) ?: ""), fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = 12.dp),
                )
                TextButton(onClick = { Prefs.lastClip = c; clip = null; Dl.enqueue(ctx, c) }) { Text("Unduh") }
                TextButton(onClick = { Prefs.lastClip = c; clip = null }) { Text("Tutup", color = Muted) }
            }
        }

        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = {
                engine = "Memperbarui…"
                scope.launch { engine = withContext(Dispatchers.IO) { Downloader.update(ctx) } }
            }) { Text("Perbarui mesin unduh", color = Muted, fontSize = 12.sp) }
            TextButton(onClick = { Store.clearFinished() }) { Text("Bersihkan daftar", color = Muted, fontSize = 12.sp) }
        }
        if (engine.isNotBlank()) Text(engine, color = Muted, fontSize = 11.sp)

        if (items.isEmpty()) {
            Text("Belum ada unduhan.", color = Muted, modifier = Modifier.padding(top = 24.dp))
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.id }) { ItemCard(it) }
        }
    }
}

@Composable
private fun Seg(label: String, on: Boolean, click: () -> Unit) {
    val m = Modifier.height(34.dp)
    val pad = PaddingValues(horizontal = 12.dp)
    if (on) Button(click, m, shape = R, contentPadding = pad) { Text(label, fontSize = 12.sp) }
    else OutlinedButton(click, m, shape = R, contentPadding = pad, border = BorderStroke(1.dp, Line)) {
        Text(label, fontSize = 12.sp, color = Ink)
    }
}

@Composable
private fun ItemCard(d: Item) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().border(1.dp, Line, R).padding(10.dp)) {
        Text(d.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        val status = when (d.st) {
            St.RUNNING -> "${(d.progress * 100).toInt()}%  ·  ${d.note}"
            else -> d.note
        }
        Text(
            (if (d.mode == Mode.AUDIO) "MP3  ·  " else "") + status,
            color = if (d.st == St.FAILED) Color(0xFFB3261E) else Muted, fontSize = 12.sp, maxLines = 3,
        )
        if (d.st == St.RUNNING || d.st == St.QUEUED) {
            if (d.progress > 0f) LinearProgressIndicator(
                progress = { d.progress }, color = Orange, trackColor = Line,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp),
            ) else LinearProgressIndicator(
                color = Orange, trackColor = Line,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            when (d.st) {
                St.DONE -> TextButton(onClick = { openItem(ctx, d) }) { Text("Buka") }
                St.RUNNING, St.QUEUED -> TextButton(onClick = { Dl.cancel(ctx, d.id) }) { Text("Batal") }
                else -> TextButton(onClick = { Dl.retry(ctx, d.id) }) { Text("Ulangi") }
            }
            if (d.st != St.RUNNING && d.st != St.QUEUED) {
                TextButton(onClick = { Store.remove(d.id) }) { Text("Hapus", color = Muted) }
            }
        }
    }
}

private fun openItem(ctx: android.content.Context, it: Item) {
    val uri = it.uri?.let { u -> Uri.parse(u) } ?: return
    val ext = it.title.substringAfterLast('.', "").lowercase()
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        Toast.makeText(ctx, "File ada di Download/SDM (tidak ada aplikasi pembuka)", Toast.LENGTH_LONG).show()
    }
}
