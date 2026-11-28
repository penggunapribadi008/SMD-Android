package app.sdm.android

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** Daftar unduhan. Aman dipakai dari thread mana pun; pendengar dipanggil di thread utama (digabung, maks ±8x/dtk). */
object Store {
    private lateinit var sp: SharedPreferences
    @Volatile
    var items: List<Item> = emptyList()
        private set
    private val lock = Any()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val firePending = AtomicBoolean(false)
    private val savePending = AtomicBoolean(false)

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    fun changed() {
        if (firePending.compareAndSet(false, true)) {
            main.postDelayed({
                firePending.set(false)
                for (l in listeners) l()
            }, 120)
        }
    }

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("items", Context.MODE_PRIVATE)
        val arr = try { JSONArray(sp.getString("list", "[]")) } catch (e: Exception) { JSONArray() }
        val list = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val x = (try { fromJson(arr.getJSONObject(i)) } catch (e: Exception) { null }) ?: continue
            // aplikasi tertutup saat mengunduh: jadikan "Dijeda" supaya bisa dilanjutkan
            list.add(if (x.st == St.RUNNING || x.st == St.QUEUED) x.copy(st = St.PAUSED, speed = 0L, note = "Terhenti (aplikasi ditutup) — ketuk lanjutkan") else x)
        }
        items = list
    }

    fun get(id: String): Item? = items.firstOrNull { it.id == id }

    fun add(i: Item) {
        synchronized(lock) { items = listOf(i) + items }
        changed(); scheduleSave()
    }

    fun update(id: String, f: (Item) -> Item) {
        synchronized(lock) { items = items.map { if (it.id == id) f(it) else it } }
        changed(); scheduleSave()
    }

    fun remove(ids: Collection<String>) {
        synchronized(lock) { items = items.filter { it.id !in ids } }
        changed(); saveNow()
    }

    fun clearFinished() {
        synchronized(lock) { items = items.filter { it.st == St.QUEUED || it.st == St.RUNNING || it.st == St.PAUSED } }
        changed(); saveNow()
    }

    fun scheduleSave() {
        if (savePending.compareAndSet(false, true)) {
            main.postDelayed({ savePending.set(false); saveNow() }, 2000)
        }
    }

    fun saveNow() {
        val arr = JSONArray()
        items.take(300).forEach { arr.put(toJson(it)) }
        sp.edit().putString("list", arr.toString()).apply()
    }

    private fun toJson(i: Item) = JSONObject()
        .put("id", i.id).put("url", i.url).put("name", i.name).put("host", i.host)
        .put("kind", i.kind.name).put("mode", i.mode.name).put("height", i.height)
        .put("st", i.st.name).put("progress", i.progress.toDouble()).put("done", i.done).put("size", i.size)
        .put("note", i.note).put("uri", i.uri ?: JSONObject.NULL).put("time", i.time)
        .put("segs", i.segs).put("cat", i.cat).put("ref", i.ref).put("abr", i.abr).put("origin", i.origin).put("custom", i.custom)

    private fun fromJson(o: JSONObject): Item {
        // kompatibel dengan build lama (kunci "title", tanpa kind/size/cat)
        val name = if (o.has("name")) o.getString("name") else o.optString("title", "unduhan")
        val url = o.getString("url")
        val st = St.values().firstOrNull { it.name == o.optString("st") } ?: St.FAILED
        return Item(
            id = o.getString("id"), url = url, name = name,
            host = o.optString("host", Fmt.hostOf(url)),
            kind = Kind.values().firstOrNull { it.name == o.optString("kind") } ?: Kind.AUTO,
            mode = if (o.optString("mode") == "AUDIO") Mode.AUDIO else Mode.VIDEO,
            height = o.optInt("height", 1080),
            st = st, progress = o.optDouble("progress", 0.0).toFloat(),
            done = o.optLong("done", 0L), size = o.optLong("size", 0L), speed = 0L,
            note = o.optString("note", ""),
            uri = if (o.isNull("uri")) null else o.optString("uri"),
            time = o.optLong("time", System.currentTimeMillis()),
            segs = o.optString("segs", ""),
            cat = o.optString("cat", Fmt.category(name)),
            ref = o.optString("ref", ""),
            abr = o.optInt("abr", 192),
            origin = o.optString("origin", ""),
            custom = o.optString("custom", ""),
        )
    }
}

/** Pengaturan (sama seperti di PC: tema, koneksi, batas kecepatan). */
object Prefs {
    private lateinit var sp: SharedPreferences

    var mode: Mode = Mode.VIDEO
        set(v) { field = v; put { putString("mode", v.name) } }
    var height: Int = 1080          // 0 = terbaik
        set(v) { field = v; put { putInt("height", v) } }
    var theme: Int = 0              // 0 ikut sistem, 1 terang, 2 gelap
        set(v) { field = v; put { putInt("theme", v) } }
    var connections: Int = 4
        set(v) { field = v; put { putInt("conn", v) } }
    var parallel: Int = 2
        set(v) { field = v; put { putInt("parallel", v) } }
    var limitKB: Int = 0            // 0 = tanpa batas
        set(v) { field = v; put { putInt("limit", v) } }
    var lastUpdate: Long = 0L
        set(v) { field = v; put { putLong("lastUpdate", v) } }
    var abr: Int = 192              // bitrate audio kbps: 128 / 192 / 256 / 320
        set(v) { field = v; put { putInt("abr", v) } }
    var autoUpdate: Boolean = true  // periksa & pasang pembaruan dari rilis terbaru GitHub
        set(v) { field = v; put { putBoolean("autoUpdate", v) } }
    var lastCheck: Long = 0L        // waktu pemeriksaan pembaruan terakhir yang BERHASIL
        set(v) { field = v; put { putLong("lastCheck", v) } }
    var lastCheckNote: String = ""  // hasil pemeriksaan terakhir (untuk ditampilkan di Pengaturan)
        set(v) { field = v; put { putString("lastCheckNote", v) } }
    var skipVersion: String = ""    // versi yang diabaikan pengguna
        set(v) { field = v; put { putString("skipVersion", v) } }
    var remindAt: Long = 0L         // jangan ingatkan pembaruan sebelum waktu ini ("Ingatkan nanti")
        set(v) { field = v; put { putLong("remindAt", v) } }
    var askShare: Boolean = true    // tanya jenis & kualitas saat Bagikan
        set(v) { field = v; put { putBoolean("askShare", v) } }
    var lastClip: String = ""

    private fun put(f: SharedPreferences.Editor.() -> Unit) {
        if (!::sp.isInitialized) return
        val e = sp.edit()
        e.f()
        e.apply()
        Store.changed()
    }

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        mode = if (sp.getString("mode", "VIDEO") == "AUDIO") Mode.AUDIO else Mode.VIDEO
        height = sp.getInt("height", 1080)
        theme = sp.getInt("theme", 0)
        connections = sp.getInt("conn", 4)
        parallel = sp.getInt("parallel", 2)
        limitKB = sp.getInt("limit", 0)
        lastUpdate = sp.getLong("lastUpdate", 0L)
        askShare = sp.getBoolean("askShare", true)
        autoUpdate = sp.getBoolean("autoUpdate", true)
        lastCheck = sp.getLong("lastCheck", 0L)
        lastCheckNote = sp.getString("lastCheckNote", "") ?: ""
        skipVersion = sp.getString("skipVersion", "") ?: ""
        remindAt = sp.getLong("remindAt", 0L)
        abr = sp.getInt("abr", 192)
    }
}
