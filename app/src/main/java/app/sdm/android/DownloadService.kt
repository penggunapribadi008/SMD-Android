package app.sdm.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.Semaphore

class DownloadService : Service() {
    private class Task(val id: String) {
        @Volatile var wish = 0   // 0 tidak ada, 1 jeda, 2 batal/hapus
        @Volatile var fetcher: Fetcher? = null
        @Volatile var future: Future<*>? = null
    }

    private class Out(val file: File, val name: String)

    private val pool = Executors.newCachedThreadPool()
    private lateinit var gate: Semaphore
    private val tasks = ConcurrentHashMap<String, Task>()
    private lateinit var nm: NotificationManager
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var stopping = false
    private val listener: () -> Unit = { if (!stopping) nm.notify(NID, build()) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH, "Unduhan berjalan", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "Unduhan selesai", NotificationManager.IMPORTANCE_DEFAULT))
        gate = Semaphore(Prefs.parallel.coerceIn(1, 4), true)
        Store.addListener(listener)
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        stopping = false
        // Wajib segera menampilkan notifikasi latar depan.
        val n = build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NID, n)

        val id = i?.getStringExtra(Dl.EXTRA_ID)
        when (i?.action) {
            Dl.ACTION_RUN -> if (id != null) launch(id)
            Dl.ACTION_PAUSE -> if (id != null) stopTask(id, 1)
            Dl.ACTION_CANCEL -> if (id != null) stopTask(id, 2)
        }
        checkStop()
        return START_NOT_STICKY
    }

    private fun launch(id: String) {
        if (tasks.containsKey(id)) return
        val t = Task(id)
        tasks[id] = t
        t.future = pool.submit(Runnable {
            try { runTask(t) } finally {
                tasks.remove(id)
                ui.post { checkStop() }
            }
        })
    }

    private fun stopTask(id: String, wish: Int) {
        val t = tasks[id] ?: return
        t.wish = wish
        t.fetcher?.stop()
        Downloader.cancel(id)
        t.future?.cancel(true)
    }

    private fun runTask(t: Task) {
        try { gate.acquire() } catch (e: InterruptedException) { finish(t); return }
        try {
            if (t.wish != 0) { finish(t); return }
            process(t)
        } finally {
            gate.release()
        }
    }

    /** Terapkan keinginan jeda/batal. */
    private fun finish(t: Task) {
        if (t.wish == 2) {
            Store.remove(listOf(t.id))
            Storage.clean(applicationContext, t.id)
        } else {
            Store.update(t.id) { x -> x.copy(st = St.PAUSED, speed = 0L, note = "Dijeda") }
        }
    }

    private fun process(t: Task) {
        val id = t.id
        val item = Store.get(id) ?: return
        Store.update(id) { x -> x.copy(st = St.RUNNING, speed = 0L, note = "Menyiapkan…") }
        try {
            val media = when (item.kind) {
                Kind.MEDIA -> true
                Kind.FILE -> false
                Kind.AUTO -> Dl.isMediaUrl(item.url)
            }
            val out: Out = if (media) runMedia(t, item) else {
                try {
                    runFile(t, item)
                } catch (e: NotFileException) {
                    if (item.kind == Kind.FILE) throw e
                    // halaman web: coba yt-dlp (mungkin ada video di dalamnya)
                    Store.update(id) { x -> x.copy(kind = Kind.MEDIA, cat = if (x.mode == Mode.AUDIO) "music" else "video", note = "Mencari video di halaman…") }
                    runMedia(t, Store.get(id) ?: item)
                }
            }
            val cat = Fmt.category(out.name)
            val len = out.file.length()
            Store.update(id) { x -> x.copy(note = "Menyimpan ke Download/SDM…", progress = 1f, speed = 0L) }
            val uri = Storage.save(applicationContext, out.file, out.name, cat)
            Store.update(id) { x ->
                x.copy(st = St.DONE, progress = 1f, done = len, size = len, speed = 0L, name = out.name, cat = cat, uri = uri, note = "Selesai", segs = "")
            }
            Storage.clean(applicationContext, id)
            notifyDone(out.name, uri)
        } catch (e: Exception) {
            if (t.wish != 0 || e is StoppedException || e is InterruptedException) {
                if (t.wish == 0) t.wish = 1
                finish(t)
            } else {
                Store.update(id) { x -> x.copy(st = St.FAILED, speed = 0L, note = Errors.friendly(e)) }
            }
        }
    }

    private fun runFile(t: Task, item: Item): Out {
        val id = t.id
        val f = Fetcher(applicationContext, item, object : Fetcher.Cb {
            override fun meta(name: String, size: Long) {
                Store.update(id) { x -> x.copy(name = name, size = size, cat = Fmt.category(name), note = "Mengunduh…") }
            }

            override fun progress(done: Long, size: Long, speed: Long, segs: String) {
                Store.update(id) { x ->
                    if (x.st != St.RUNNING) x
                    else x.copy(
                        done = done, size = if (size > 0L) size else x.size, speed = speed, segs = segs,
                        progress = if (size > 0L) (done.toFloat() / size.toFloat()).coerceIn(0f, 1f) else 0f,
                        note = "Mengunduh…",
                    )
                }
            }
        })
        t.fetcher = f
        if (t.wish != 0) throw StoppedException()
        val d = f.run()
        return Out(d.file, d.name)
    }

    private fun runMedia(t: Task, item: Item): Out {
        val id = t.id
        var name = ""
        val file = Downloader.run(applicationContext, item) { p, line ->
            val mark = "Destination: "
            if (line.contains(mark)) name = line.substringAfter(mark).substringAfterLast('/')
            Store.update(id) { x ->
                if (x.st != St.RUNNING) x
                else x.copy(progress = p, note = line, name = if (name.isNotBlank()) name else x.name, cat = if (x.mode == Mode.AUDIO) "music" else "video")
            }
        }
        return Out(file, file.name)
    }

    private fun checkStop() {
        if (tasks.isEmpty()) {
            stopping = true
            Store.saveNow()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun build(): Notification {
        val list = Store.items
        val active = list.filter { it.st == St.RUNNING || it.st == St.QUEUED }
        val cur = active.firstOrNull { it.st == St.RUNNING } ?: active.firstOrNull()
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(if (active.isEmpty()) "Smart Download Manager" else "Mengunduh ${active.size} item")
            .setContentText(if (cur != null) cur.name + " · " + (cur.progress * 100).toInt() + "%" else "Siap")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (cur != null) b.setProgress(100, (cur.progress * 100).toInt(), cur.progress <= 0f)
        return b.build()
    }

    private fun notifyDone(name: String, uri: String) {
        try {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), Storage.mimeOf(name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(this, uri.hashCode(), view, PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(this, CH_DONE)
                .setSmallIcon(R.drawable.ic_check)
                .setContentTitle("Unduhan selesai")
                .setContentText(name)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(uri.hashCode(), n)
        } catch (e: Exception) { }
    }

    override fun onDestroy() {
        running = false
        Store.removeListener(listener)
        pool.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val CH = "sdm_downloads"
        private const val CH_DONE = "sdm_done"
        private const val NID = 1
        @Volatile var running = false
    }
}
