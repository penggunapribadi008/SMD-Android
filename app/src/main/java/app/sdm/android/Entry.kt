package app.sdm.android

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf

/** Bagikan → "Unduh via SDM": menampilkan modal pilih Video/Audio + kualitas, lalu mengunduh. */
class ShareActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: intent?.getStringExtra(Intent.EXTRA_SUBJECT)
        val url = Dl.extract(text)
        if (url == null) {
            Toast.makeText(this, "Tidak ada link di yang dibagikan", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        if (!Prefs.askShare) {   // pengaturan: langsung unduh tanpa bertanya
            Dl.enqueue(this, text)
            Toast.makeText(this, "Unduhan dimulai (SDM)", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        Updater.checkIfDue(this, true)   // bila ada pembaruan, modal menampilkan pilihan Abaikan / Ingatkan nanti / Update
        setContent { SdmTheme(false) { ShareSheet(url) { finish() } } }
    }
}

/** Dipanggil tombol cepat: membaca clipboard (Android hanya mengizinkan saat jendela ini fokus). */
class ClipActivity : ComponentActivity() {
    private var done = false
    private val clipUrl = mutableStateOf<String?>(null)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            SdmTheme(false) {
                val u = clipUrl.value
                if (u != null) ShareSheet(u) { finish() }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || done) return
        done = true
        val text = Dl.readClip(this)
        val url = Dl.extract(text)
        if (url == null) {
            Toast.makeText(this, "Tidak ada link di clipboard", Toast.LENGTH_SHORT).show()
            finish()
        } else if (!Prefs.askShare) {
            Dl.enqueue(this, text)
            Toast.makeText(this, "Unduhan dimulai (SDM)", Toast.LENGTH_SHORT).show()
            finish()
        } else {
            Updater.checkIfDue(this, true)
            clipUrl.value = url
        }
    }
}

/** Tombol di panel Pengaturan Cepat: salin link, tarik panel, ketuk "Unduh clipboard". */
class ClipTile : TileService() {
    override fun onStartListening() {
        qsTile?.apply { state = Tile.STATE_INACTIVE; updateTile() }
    }

    override fun onClick() {
        val i = Intent(this, ClipActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
