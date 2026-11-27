package app.sdm.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)
    private val jobs = ConcurrentHashMap<String, Job>()
    private lateinit var nm: NotificationManager

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH, "Unduhan", NotificationManager.IMPORTANCE_LOW))
        scope.launch { Store.items.collect { nm.notify(NID, build(it)) } }
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        // Wajib segera menampilkan notifikasi latar depan.
        val n = build(Store.items.value)
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NID, n)

        val id = i?.getStringExtra(Dl.EXTRA_ID)
        when (i?.action) {
            Dl.ACTION_RUN -> if (id != null) launchJob(id)
            Dl.ACTION_CANCEL -> if (id != null) cancelJob(id)
        }
        checkStop()
        return START_NOT_STICKY
    }

    private fun launchJob(id: String) {
        if (jobs.containsKey(id)) return
        val job = scope.launch { gate.withPermit { process(id) } }
        jobs[id] = job
        job.invokeOnCompletion { jobs.remove(id); checkStop() }
    }

    private fun cancelJob(id: String) {
        Store.update(id) { if (it.st == St.QUEUED || it.st == St.RUNNING) it.copy(st = St.CANCELED, note = "Dibatalkan") else it }
        Downloader.cancel(id)
        jobs[id]?.cancel()
    }

    private suspend fun process(id: String) {
        val item = Store.get(id) ?: return
        if (item.st == St.CANCELED) return
        Store.update(id) { it.copy(st = St.RUNNING, note = "Menyiapkan…") }
        try {
            val r = Downloader.run(applicationContext, item) { p, line ->
                Store.update(id, persist = false) { if (it.st == St.RUNNING) it.copy(progress = p, note = line) else it }
            }
            Store.update(id) { it.copy(st = St.DONE, progress = 1f, title = r.name, uri = r.uri, note = "Selesai") }
        } catch (e: CancellationException) {
            Store.update(id) { if (it.st == St.RUNNING) it.copy(st = St.CANCELED, note = "Dibatalkan") else it }
            throw e
        } catch (e: Exception) {
            if (Store.get(id)?.st == St.CANCELED) return
            Store.update(id) { it.copy(st = St.FAILED, note = Downloader.friendly(e.message)) }
        }
    }

    private fun checkStop() {
        if (Store.items.value.none { it.st == St.QUEUED || it.st == St.RUNNING } && jobs.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun build(list: List<Item>): Notification {
        val active = list.filter { it.st == St.RUNNING || it.st == St.QUEUED }
        val cur = active.firstOrNull { it.st == St.RUNNING } ?: active.firstOrNull()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(if (active.isEmpty()) "Smart Download Manager" else "Mengunduh ${active.size} item")
            .setContentText(cur?.let { "${it.title} · ${(it.progress * 100).toInt()}%" } ?: "Siap")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (cur != null) b.setProgress(100, (cur.progress * 100).toInt(), cur.progress <= 0f)
        return b.build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CH = "sdm_downloads"
        private const val NID = 1
    }
}
