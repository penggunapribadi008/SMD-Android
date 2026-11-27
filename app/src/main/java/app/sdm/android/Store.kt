package app.sdm.android

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

enum class Mode { VIDEO, AUDIO }
enum class St { QUEUED, RUNNING, DONE, FAILED, CANCELED }

data class Item(
    val id: String,
    val url: String,
    val title: String,
    val mode: Mode,
    val st: St,
    val progress: Float,
    val note: String,
    val uri: String?,
    val time: Long,
)

/** Daftar unduhan (disimpan ke SharedPreferences saat status berubah). */
object Store {
    private lateinit var sp: SharedPreferences
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("items", Context.MODE_PRIVATE)
        val arr = try { JSONArray(sp.getString("list", "[]")) } catch (e: Exception) { JSONArray() }
        _items.value = (0 until arr.length()).mapNotNull { i ->
            runCatching { fromJson(arr.getJSONObject(i)) }.getOrNull()
        }.map {
            if (it.st == St.RUNNING || it.st == St.QUEUED) it.copy(st = St.FAILED, note = "Terhenti (aplikasi ditutup)") else it
        }
    }

    fun get(id: String): Item? = _items.value.firstOrNull { it.id == id }

    fun add(i: Item) {
        _items.update { listOf(i) + it }
        save()
    }

    fun update(id: String, persist: Boolean = true, f: (Item) -> Item) {
        _items.update { l -> l.map { if (it.id == id) f(it) else it } }
        if (persist) save()
    }

    fun remove(id: String) {
        _items.update { l -> l.filter { it.id != id } }
        save()
    }

    fun clearFinished() {
        _items.update { l -> l.filter { it.st == St.QUEUED || it.st == St.RUNNING } }
        save()
    }

    private fun save() {
        val arr = JSONArray()
        _items.value.take(200).forEach { arr.put(toJson(it)) }
        sp.edit().putString("list", arr.toString()).apply()
    }

    private fun toJson(i: Item) = JSONObject()
        .put("id", i.id).put("url", i.url).put("title", i.title).put("mode", i.mode.name)
        .put("st", i.st.name).put("progress", i.progress.toDouble()).put("note", i.note)
        .put("uri", i.uri ?: JSONObject.NULL).put("time", i.time)

    private fun fromJson(o: JSONObject) = Item(
        id = o.getString("id"), url = o.getString("url"), title = o.getString("title"),
        mode = Mode.valueOf(o.getString("mode")), st = St.valueOf(o.getString("st")),
        progress = o.getDouble("progress").toFloat(), note = o.optString("note", ""),
        uri = if (o.isNull("uri")) null else o.getString("uri"), time = o.getLong("time"),
    )
}

/** Pengaturan sederhana. */
object Prefs {
    private lateinit var sp: SharedPreferences
    var mode by mutableStateOf(Mode.VIDEO)
    var height by mutableIntStateOf(1080) // 0 = terbaik
    var lastClip: String = ""

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
        mode = if (sp.getString("mode", "VIDEO") == "AUDIO") Mode.AUDIO else Mode.VIDEO
        height = sp.getInt("height", 1080)
    }

    fun chooseMode(m: Mode) { mode = m; sp.edit().putString("mode", m.name).apply() }
    fun chooseHeight(h: Int) { height = h; sp.edit().putInt("height", h).apply() }
}
