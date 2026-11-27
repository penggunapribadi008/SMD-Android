package app.sdm.android

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/** Bagikan → "Unduh via SDM": tanpa layar, langsung memulai unduhan lalu menutup diri. */
class ShareActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: intent?.getStringExtra(Intent.EXTRA_SUBJECT)
        val ok = Dl.enqueue(this, text)
        Toast.makeText(this, if (ok) "Unduhan dimulai (SDM)" else "Tidak ada link di yang dibagikan", Toast.LENGTH_SHORT).show()
        finish()
    }
}

/** Dipanggil tombol cepat: membaca clipboard (Android hanya mengizinkan saat jendela ini fokus). */
class ClipActivity : Activity() {
    private var done = false
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || done) return
        done = true
        val ok = Dl.enqueue(this, Dl.readClip(this))
        Toast.makeText(this, if (ok) "Unduhan dimulai (SDM)" else "Tidak ada link di clipboard", Toast.LENGTH_SHORT).show()
        finish()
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
