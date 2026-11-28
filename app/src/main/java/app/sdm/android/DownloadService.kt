package app.sdm.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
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
        @Volatile var startedAt = 0L
    }

    private class Out(val file: File, val name: String)

    private val pool = Executors.newCachedThreadPool()
    private lateinit var gate: Semaphore
    private val tasks = ConcurrentHashMap<String, Task>()
    private lateinit var nm: NotificationManager
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var stopping = false
    private var notifyPending = false
    private val shown = HashSet<Int>()   // id notifikasi per-unduhan yang sedang tampil (thread utama saja)
    private val listener: () -> Unit = {
        if (!stopping && !notifyPending) {
            notifyPending = true
            ui.postDelayed({ notifyPending = false; if (!stopping) refresh() }, 500)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH, "Unduhan berjalan", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_DONE, "Unduhan selesai", NotificationManager.IMPORTANCE_DEFAULT))
        // pop-up (heads-up) saat unduhan dimulai / selesai / gagal, seperti Chrome; tanpa suara
        val ev = NotificationChannel(CH_EVENT, "Pemberitahuan unduhan (pop-up)", NotificationManager.IMPORTANCE_HIGH)
        ev.setSound(null, null)
        ev.enableVibration(false)
        nm.createNotificationChannel(ev)
        gate = Semaphore(Prefs.parallel.coerceIn(1, 4), true)
        Store.addListener(listener)
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        stopping = false
        // Wajib segera menampilkan notifikasi latar depan.
        val n = buildMain()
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
        t.startedAt = System.currentTimeMillis()
        notifyStarted(id, item.name)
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
            if (cat == "video" && !Thumbs.file(applicationContext, id).exists()) Thumbs.fromFile(applicationContext, id, out.file)
            Storage.clean(applicationContext, id)
            notifyDone(out.name, uri)
            clearFailedFor(item)
        } catch (e: Exception) {
            if (t.wish != 0 || e is StoppedException || e is InterruptedException) {
                if (t.wish == 0) t.wish = 1
                finish(t)
            } else {
                val msg = Errors.friendly(e)
                Store.update(id) { x -> x.copy(st = St.FAILED, speed = 0L, note = msg) }
                notifyFailed(Store.get(id)?.name ?: item.name, msg)
            }
        }
    }

    /** Setelah berhasil, buang item gagal dari tautan/halaman yang sama (mis. alamat halaman yang tadi gagal). */
    private fun clearFailedFor(done: Item) {
        val urls = setOf(done.url, done.ref, done.origin).filter { it.isNotEmpty() }
        val pageHost = Fmt.hostOf(if (done.ref.isNotEmpty()) done.ref else done.url)
        val ids = Store.items
            .filter { f -> f.st == St.FAILED && (f.url in urls || (Errors.needsBrowser(f.note) && Fmt.hostOf(f.url) == pageHost)) }
            .map { it.id }
        if (ids.isNotEmpty()) Dl.delete(applicationContext, ids, false)
    }

    private fun runFile(t: Task, item: Item): Out {
        val id = t.id
        val f = Fetcher(applicationContext, item, object : Fetcher.Cb {
            override fun meta(name: String, size: Long) {
                val shown = Fmt.finalName(item.custom, name)
                Store.update(id) { x -> x.copy(name = shown, size = size, cat = Fmt.category(shown), note = "Mengunduh…") }
                if (System.currentTimeMillis() - t.startedAt < 4000L) notifyStarted(id, shown)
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
        return Out(d.file, Fmt.finalName(item.custom, d.name))
    }

    private fun runMedia(t: Task, item: Item): Out {
        val id = t.id
        var name = ""
        val file = Downloader.run(applicationContext, item) { p, line ->
            val mark = "Destination: "
            if (line.contains(mark)) {
                val first = name.isBlank()
                name = line.substringAfter(mark).substringAfterLast('/')
                if (first && System.currentTimeMillis() - t.startedAt < 4000L) notifyStarted(id, name)
            }
            Store.update(id) { x ->
                if (x.st != St.RUNNING) x
                else x.copy(progress = p, note = line, name = if (name.isNotBlank()) Fmt.finalName(item.custom, name) else x.name, cat = if (x.mode == Mode.AUDIO) "music" else "video")
            }
        }
        return Out(file, Fmt.finalName(item.custom, file.name))
    }

    private fun checkStop() {
        if (tasks.isEmpty()) {
            stopping = true
            Store.saveNow()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun itemNid(id: String): Int = (id.hashCode() and 0x0FFFFFFF) or 0x10000000

    /** Daftar notifikasi per-unduhan (bila >1 berjalan) dan notifikasi latar depan. */
    private fun refresh() {
        val running = Store.items.filter { it.st == St.RUNNING }
        nm.notify(NID, buildMain())
        val want = HashSet<Int>()
        if (running.size >= 2) {
            for (d in running) {
                val n = itemNid(d.id)
                want.add(n)
                nm.notify(n, buildItem(d))
            }
        }
        for (n in shown.toList()) if (n !in want) nm.cancel(n)
        shown.clear()
        shown.addAll(want)
    }

    private fun action(label: String, icon: Int, act: String, id: String): Notification.Action {
        val i = Intent(this, DownloadService::class.java).setAction(act).putExtra(Dl.EXTRA_ID, id).setData(Uri.parse("sdm://task/$id"))
        val pi = PendingIntent.getService(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(this, icon), label, pi).build()
    }

    private fun openApp(): PendingIntent =
        PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    /** "45% · 2,3 MB/s · 1 mnt lagi" */
    private fun statusLine(d: Item): String {
        val parts = ArrayList<String>()
        if (d.progress > 0f) parts.add((d.progress * 100).toInt().toString() + "%")
        if (d.speed > 0L) parts.add(Fmt.speed(d.speed))
        if (d.size > 0L && d.speed > 0L) parts.add(Fmt.time((d.size - d.done) / d.speed) + " lagi")
        if (parts.size >= 2) return parts.joinToString(" · ")
        val note = d.note.take(70)
        return if (parts.isEmpty()) note else parts[0] + " · " + note
    }

    private fun buildItem(d: Item): Notification {
        val pct = (d.progress * 100).toInt().coerceIn(0, 100)
        val b = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(d.name)
            .setContentText(statusLine(d))
            .setContentIntent(openApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_PROGRESS)
        b.setProgress(100, pct, d.progress <= 0f)
        b.addAction(action("Jeda", R.drawable.ic_pause, Dl.ACTION_PAUSE, d.id))
        b.addAction(action("Batal", R.drawable.ic_close, Dl.ACTION_CANCEL, d.id))
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return b.build()
    }

    private fun buildMain(): Notification {
        val list = Store.items
        val running = list.filter { it.st == St.RUNNING }
        if (running.size == 1) return buildItem(running[0])
        val queued = list.count { it.st == St.QUEUED }
        val b = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_download)
            .setContentIntent(openApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_PROGRESS)
        if (running.isEmpty()) {
            b.setContentTitle("Smart Download Manager")
            b.setContentText(if (queued > 0) "Menunggu $queued unduhan…" else "Menyiapkan unduhan…")
            b.setProgress(0, 0, true)
        } else {
            val speed = running.sumOf { it.speed }
            val total = running.sumOf { it.size }
            val done = running.sumOf { it.done }
            b.setContentTitle("Mengunduh ${running.size} file")
            b.setContentText((if (speed > 0L) Fmt.speed(speed) else "—") + (if (queued > 0) " · $queued menunggu" else ""))
            if (total > 0L) b.setProgress(100, (done * 100 / total).toInt().coerceIn(0, 100), false) else b.setProgress(0, 0, true)
        }
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return b.build()
    }

    private fun startNid(id: String): Int = (id.hashCode() and 0x0FFFFFFF) or 0x20000000

    /** Pop-up singkat "Unduhan dimulai" (hilang sendiri setelah beberapa detik). */
    private fun notifyStarted(id: String, name: String) {
        try {
            val n = Notification.Builder(this, CH_EVENT)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle("Unduhan dimulai")
                .setContentText(name)
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(5000)
                .setCategory(Notification.CATEGORY_STATUS)
                .build()
            nm.notify(startNid(id), n)
        } catch (e: Exception) { }
    }

    private fun notifyFailed(name: String, msg: String) {
        try {
            val n = Notification.Builder(this, CH_EVENT)
                .setSmallIcon(R.drawable.ic_info)
                .setContentTitle("Unduhan gagal")
                .setContentText(name + " — " + msg)
                .setStyle(Notification.BigTextStyle().bigText(name + "\n" + msg))
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build()
            nm.notify(("fail" + name).hashCode(), n)
        } catch (e: Exception) { }
    }

    private fun notifyDone(name: String, uri: String) {
        try {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), Storage.mimeOf(name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(this, uri.hashCode(), view, PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(this, CH_EVENT)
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
        for (n in shown) nm.cancel(n)
        pool.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val CH = "sdm_downloads"
        private const val CH_DONE = "sdm_done"
        private const val CH_EVENT = "sdm_events"
        private const val NID = 1
        @Volatile var running = false
    }
}
