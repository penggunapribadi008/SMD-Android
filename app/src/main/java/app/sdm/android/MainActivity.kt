package app.sdm.android

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)
    private val browse = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        browse.value = intent?.getStringExtra(EXTRA_BROWSE)
        setContent { AppRoot(resumeTick.intValue, browse.value) { browse.value = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val u = intent.getStringExtra(EXTRA_BROWSE)
        if (u != null) browse.value = u
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue = resumeTick.intValue + 1
    }

    companion object {
        const val EXTRA_BROWSE = "app.sdm.android.BROWSE"
    }
}

private sealed class Dlg {
    class New(val initial: String) : Dlg()
    class Delete(val ids: List<String>) : Dlg()
}

@Composable
private fun AppRoot(resumeTick: Int, browse: String?, onBrowseConsumed: () -> Unit) {
    val tick = rememberStoreTick()
    SdmTheme(true) {
        val pal = LocalPal.current
        Box(Modifier.fillMaxSize().background(pal.bg)) {
            var screen by rememberSaveable { mutableStateOf("home") }
            var browseUrl by remember { mutableStateOf("") }
            LaunchedEffect(browse) {
                if (browse != null) {
                    browseUrl = browse
                    screen = "browser"
                    onBrowseConsumed()
                }
            }
            UpdateHost()
            if (screen == "settings") {
                BackHandler { screen = "home" }
                SettingsScreen(onBack = { screen = "home" })
            } else if (screen == "browser") {
                BrowserScreen(browseUrl) { screen = "home" }
            } else {
                Home(
                    resumeTick, tick.value,
                    openSettings = { screen = "settings" },
                    openBrowser = { browseUrl = ""; screen = "browser" },
                )
            }
        }
    }
}

@Composable
private fun Home(resumeTick: Int, tick: Int, openSettings: () -> Unit, openBrowser: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val all = remember(tick) { Store.items }

    var lib by remember { mutableStateOf("all") }
    var cat by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var sortKey by remember { mutableStateOf(0) }
    var sortAsc by remember { mutableStateOf(true) }
    var dateF by remember { mutableStateOf(0) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var dialog by remember { mutableStateOf<Dlg?>(null) }
    var clip by remember { mutableStateOf<String?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        if (Prefs.autoUpdate && System.currentTimeMillis() - Prefs.lastCheck > 6L * 3600_000L) {
            Prefs.lastCheck = System.currentTimeMillis()
            Updater.check(ctx, false)
        }
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // Clipboard baru bisa dibaca setelah jendela fokus: tunggu sebentar.
    LaunchedEffect(resumeTick) {
        delay(450)
        val t = Dl.readClip(ctx)
        clip = if (t != null && Dl.extract(t) != null && t != Prefs.lastClip) t else null
    }
    LaunchedEffect(all) {
        sel = sel.filter { id -> all.any { it.id == id } }.toSet()
    }

    val view = remember(all, lib, cat, query, sortKey, sortAsc, dateF) {
        var l = all.filter { d ->
            (lib == "all" || (lib == "running" && d.st == St.RUNNING) || (lib == "done" && d.st == St.DONE) || (lib == "queued" && d.st == St.QUEUED)) &&
                (cat == "all" || d.cat == cat) && Fmt.dateOk(d.time, dateF) &&
                (query.isBlank() || d.name.contains(query, true) || d.url.contains(query, true))
        }
        if (sortKey != 0) {
            val cmp: Comparator<Item> = when (sortKey) {
                1 -> compareBy<Item> { it.name.lowercase() }
                2 -> compareBy<Item> { it.size }
                3 -> compareBy<Item> { it.progress }
                4 -> compareBy<Item> { Fmt.statusText(it.st) }
                5 -> compareBy<Item> { it.time }
                else -> compareBy<Item> { Fmt.typeLabel(it.name) }
            }
            l = l.sortedWith(if (sortAsc) cmp else cmp.reversed())
        }
        l
    }

    val targets = if (sel.isEmpty()) view else view.filter { it.id in sel }
    val canResume = targets.any { it.st == St.PAUSED || it.st == St.QUEUED || it.st == St.FAILED }
    val canPause = targets.any { it.st == St.RUNNING || it.st == St.QUEUED }
    val title = if (cat != "all") Fmt.catLabel(cat) else when (lib) {
        "running" -> "Sedang Berjalan"
        "done" -> "Unduhan Selesai"
        "queued" -> "Antrian"
        else -> "Semua Unduhan"
    }

    fun toast(msg: String) { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    fun menu(d: Item, a: String) {
        when (a) {
            "open_file" -> openItem(ctx, d)
            "open_folder" -> openFolder(ctx)
            "browse" -> openBrowserWith(ctx, d.url)
            "pause" -> Dl.pause(ctx, d.id)
            "resume" -> Dl.resume(ctx, d.id)
            "redownload" -> Dl.redownload(ctx, d.id)
            "copy_link" -> { copyText(ctx, d.url); toast("Tautan disalin") }
            "copy_err" -> { copyText(ctx, d.note); toast("Pesan galat disalin") }
            "delete" -> dialog = Dlg.Delete(listOf(d.id))
        }
    }

    fun newDialog() {
        val c = Dl.extract(Dl.readClip(ctx)) ?: ""
        dialog = Dlg.New(c)
    }

    BackHandler(enabled = sel.isNotEmpty()) { sel = emptySet() }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = p.bg, drawerShape = RectangleShape, modifier = Modifier.width(290.dp)) {
                Sidebar(
                    all, lib, cat,
                    onLib = { lib = it; cat = "all"; scope.launch { drawer.close() } },
                    onCat = { cat = it; lib = "all"; scope.launch { drawer.close() } },
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            Column(Modifier.fillMaxSize()) {
                if (sel.isEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBtn("menu", { scope.launch { drawer.open() } }, 40.dp)
                        Spacer(Modifier.width(6.dp))
                        Column(Modifier.weight(1f)) {
                            T(title, p.text, 20f, FontWeight.SemiBold, 1)
                            T(view.size.toString() + " file", p.mute, 12f, maxLines = 1)
                        }
                        RoundBtn("globe", openBrowser)
                        Spacer(Modifier.width(8.dp))
                        RoundBtn("settings", openSettings)
                    }
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.padding(horizontal = 16.dp)) { SearchField(query) { query = it } }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        DateChip(dateF) { dateF = it }
                        Spacer(Modifier.width(8.dp))
                        SortChip(sortKey, sortAsc) { k ->
                            if (k == sortKey && k != 0) sortAsc = !sortAsc else { sortKey = k; sortAsc = true }
                        }
                        Spacer(Modifier.weight(1f))
                        RoundBtn("play", { targets.forEach { Dl.resume(ctx, it.id) } }, enabled = canResume, size = 36.dp)
                        Spacer(Modifier.width(8.dp))
                        RoundBtn("pause", { targets.forEach { Dl.pause(ctx, it.id) } }, enabled = canPause, size = 36.dp)
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconBtn("close", { sel = emptySet() }, 40.dp)
                        Spacer(Modifier.width(6.dp))
                        T(sel.size.toString() + " dipilih", p.text, 18f, FontWeight.SemiBold, 1, Modifier.weight(1f))
                        IconBtn("grid", { sel = view.map { it.id }.toSet() }, 40.dp)
                        IconBtn("play", { targets.forEach { Dl.resume(ctx, it.id) } }, 40.dp, enabled = canResume)
                        IconBtn("pause", { targets.forEach { Dl.pause(ctx, it.id) } }, 40.dp, enabled = canPause)
                        IconBtn("trash", { dialog = Dlg.Delete(sel.toList()) }, 40.dp, tint = p.err)
                    }
                }

                val c = clip
                if (c != null && sel.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp)
                            .clip(RoundedCornerShape(4.dp)).border(BorderStroke(1.dp, p.line), RoundedCornerShape(4.dp)).padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ico("link", p.mute, 16.dp)
                        Spacer(Modifier.width(8.dp))
                        T(Dl.extract(c) ?: "", p.text, 12f, maxLines = 1, modifier = Modifier.weight(1f))
                        TextBtn("Unduh") { Prefs.lastClip = c; clip = null; dialog = Dlg.New(Dl.extract(c) ?: "") }
                        TextBtn("Tutup", p.mute) { Prefs.lastClip = c; clip = null }
                    }
                }

                Spacer(Modifier.height(8.dp))
                HLine()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (view.isEmpty()) {
                        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Ico("download", p.mute, 40.dp)
                            Spacer(Modifier.height(8.dp))
                            T("Belum ada unduhan di sini", p.text, 15f, FontWeight.SemiBold, align = TextAlign.Center)
                            Spacer(Modifier.height(4.dp))
                            T("Ketuk + (salin tautan dulu) atau bagikan link ke “Unduh via SDM”.", p.mute, 12.5f, align = TextAlign.Center)
                        }
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(view, key = { it.id }) { d ->
                                DlRow(
                                    d, d.id in sel,
                                    onTap = {
                                        if (sel.isNotEmpty()) sel = if (d.id in sel) sel - d.id else sel + d.id
                                        else if (d.st == St.DONE) openItem(ctx, d)
                                    },
                                    onLong = { sel = if (d.id in sel) sel - d.id else sel + d.id },
                                    onQuick = {
                                        when (d.st) {
                                            St.RUNNING -> Dl.pause(ctx, d.id)
                                            St.DONE -> openFolder(ctx)
                                            St.FAILED ->
                                                if (Errors.needsBrowser(d.note)) openBrowserWith(ctx, d.url) else Dl.resume(ctx, d.id)
                                            else -> Dl.resume(ctx, d.id)
                                        }
                                    },
                                    onMenu = { a -> menu(d, a) },
                                )
                            }
                            item { Spacer(Modifier.height(88.dp)) }
                        }
                    }
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(16.dp).size(54.dp).clip(RoundedCornerShape(10.dp))
                            .background(p.acc).clickable { newDialog() },
                        contentAlignment = Alignment.Center,
                    ) { Ico("plus", p.onAcc, 24.dp) }
                }

                // footer seperti di PC
                Row(
                    Modifier.fillMaxWidth().background(p.side).padding(horizontal = 16.dp).height(34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val running = all.filter { it.st == St.RUNNING }
                    Ico("download", p.mute, 15.dp)
                    Spacer(Modifier.width(8.dp))
                    T(Fmt.speed(running.sumOf { it.speed }), p.text, 12f, FontWeight.SemiBold, 1)
                    Spacer(Modifier.width(8.dp))
                    T("· " + running.size + " aktif", p.mute, 12f, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    if (Prefs.limitKB > 0) T("Batas " + Fmt.speed(Prefs.limitKB * 1024L), p.mute, 12f, maxLines = 1)
                }
            }
        }
    }

    when (val d = dialog) {
        is Dlg.New -> NewDialog(
            initial = d.initial,
            onDismiss = { dialog = null },
            onStart = { url, kind, mode, h, a ->
                Dl.add(ctx, url, kind, mode, h, "", a)
                dialog = null
                toast("Unduhan dimulai")
            },
        )
        is Dlg.Delete -> ConfirmDialog(
            title = "Hapus unduhan?",
            text = if (d.ids.size == 1) (Store.get(d.ids[0])?.name ?: "") else d.ids.size.toString() + " unduhan akan dihapus dari daftar.",
            check = "Hapus juga file dari penyimpanan",
            okText = "Hapus",
            danger = true,
            onConfirm = { withFile ->
                Dl.delete(ctx, d.ids, withFile)
                sel = emptySet()
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        null -> { }
    }
}

@Composable
private fun TextBtn(label: String, color: Color? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    Box(Modifier.height(40.dp).clickable(onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        T(label, color ?: p.acc, 13f, FontWeight.SemiBold, 1)
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    val p = LocalPal.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(shape).background(if (focused) p.bg else p.side)
            .border(BorderStroke(1.dp, if (focused) p.acc else Color.Transparent), shape).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico("search", p.mute, 16.dp)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) T("Cari nama file atau URL…", p.mute, 13f, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = TextStyle(color = p.text, fontSize = 13.sp), cursorBrush = SolidColor(p.acc),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) IconBtn("close", { onChange("") }, 36.dp)
    }
}

@Composable
private fun ChipBtn(icon: String, label: String, active: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier.height(34.dp).clip(shape).background(if (active) p.sel else Color.Transparent)
            .border(BorderStroke(1.dp, if (active) p.acc else p.line), shape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (active) p.acc else p.mute
        Ico(icon, c, 15.dp)
        Spacer(Modifier.width(6.dp))
        T(label, c, 12f, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Ico("chev", c, 12.dp)
    }
}

@Composable
private fun DateChip(f: Int, onPick: (Int) -> Unit) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    Box {
        ChipBtn("clock", Fmt.dateLabel(f), f != 0) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(p.card)) {
            for (i in 0..4) {
                DropdownMenuItem(
                    text = { T(Fmt.dateLabel(i), if (i == f) p.acc else p.text, 13f, if (i == f) FontWeight.SemiBold else null) },
                    onClick = { open = false; onPick(i) },
                    trailingIcon = { if (i == f) Ico("check", p.acc, 14.dp) },
                )
            }
        }
    }
}

private val SORTS = listOf(0 to "Urutan bawaan", 1 to "Nama File", 2 to "Ukuran", 3 to "Progress", 5 to "Tanggal", 4 to "Status", 6 to "Type")

@Composable
private fun SortChip(key: Int, asc: Boolean, onPick: (Int) -> Unit) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    Box {
        ChipBtn("sort", if (key == 0) "Urutkan" else (SORTS.firstOrNull { it.first == key }?.second ?: "Urutkan"), key != 0) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(p.card)) {
            for (s in SORTS) {
                DropdownMenuItem(
                    text = { T(s.second, if (s.first == key) p.acc else p.text, 13f, if (s.first == key) FontWeight.SemiBold else null) },
                    onClick = { open = false; onPick(s.first) },
                    trailingIcon = { if (s.first == key && key != 0) T(if (asc) "↑" else "↓", p.acc, 14f, FontWeight.Bold) },
                )
            }
        }
    }
}

@Composable
private fun NavItem(icon: String, label: String, count: Int, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(4.dp)).background(if (on) p.sel else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(icon, if (on) p.text else p.mute, 18.dp)
        Spacer(Modifier.width(13.dp))
        T(label, p.text, 13.5f, if (on) FontWeight.SemiBold else FontWeight.Normal, 1, Modifier.weight(1f))
        Box(Modifier.clip(RoundedCornerShape(3.dp)).background(if (on) p.line else p.side).padding(horizontal = 7.dp, vertical = 2.dp)) {
            T(count.toString(), if (on) p.text else p.mute, 11f, FontWeight.SemiBold, 1)
        }
    }
}

@Composable
private fun Sidebar(all: List<Item>, lib: String, cat: String, onLib: (String) -> Unit, onCat: (String) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val version = remember { Updater.current(ctx) }
    val total = all.filter { it.st == St.DONE }.sumOf { it.size }
    Column(Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 22.dp, bottom = 16.dp)) {
        SectionLabel("PUSAT")
        NavItem("home", "Semua", all.size, lib == "all" && cat == "all") { onLib("all") }
        NavItem("play", "Berjalan", all.count { it.st == St.RUNNING }, lib == "running") { onLib("running") }
        NavItem("check", "Selesai", all.count { it.st == St.DONE }, lib == "done") { onLib("done") }
        NavItem("clock", "Antrian", all.count { it.st == St.QUEUED }, lib == "queued") { onLib("queued") }
        Spacer(Modifier.height(14.dp))
        HLine()
        Spacer(Modifier.height(8.dp))
        SectionLabel("KATEGORI")
        for (c in Fmt.CATS) {
            NavItem(c.third, c.second, all.count { it.cat == c.first }, cat == c.first) { onCat(c.first) }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(p.card)
                .border(BorderStroke(1.dp, p.line), RoundedCornerShape(6.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Ico("db", p.text, 26.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                T("Total Unduhan", p.mute, 11.5f, maxLines = 1)
                T(if (total > 0L) Fmt.size(total) else "—", p.text, 16f, FontWeight.SemiBold, 1)
            }
        }
        Spacer(Modifier.height(12.dp))
        T("v$version", p.mute, 11.5f, modifier = Modifier.fillMaxWidth(), align = TextAlign.Center)
    }
}

@Composable
private fun MenuRow(icon: String, label: String, enabled: Boolean, danger: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    DropdownMenuItem(
        text = { T(label, if (danger) p.err else p.text, 13.5f, maxLines = 1) },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = { Ico(icon, if (danger) p.err else p.mute, 16.dp) },
    )
}

@Composable
private fun StatusPill(st: St) {
    val p = LocalPal.current
    val colors = when (st) {
        St.DONE -> Pair(Color(0x2212A150), p.ok)
        St.FAILED -> Pair(Color(0x22D92D20), p.err)
        St.PAUSED -> Pair(Color(0x22D97706), p.warn)
        St.RUNNING -> Pair(p.line, p.text)
        St.QUEUED -> Pair(p.side, p.mute)
    }
    Box(
        Modifier.padding(end = 10.dp, top = 4.dp, bottom = 2.dp).clip(RoundedCornerShape(3.dp)).background(colors.first)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) { T(Fmt.statusText(st), colors.second, 11.5f, FontWeight.SemiBold, 1) }
}

/** Video yang sudah selesai: thumbnail (frame video) dengan tanda play; selain itu ikon jenis file seperti di PC. */
@Composable
private fun RowIcon(d: Item, ft: Pair<String, Long>) {
    val ctx = LocalContext.current
    val isVideo = d.st == St.DONE && d.cat == "video"
    val bmp by produceState<ImageBitmap?>(null, d.id, d.uri, d.st) {
        value = if (isVideo) withContext(Dispatchers.IO) { Thumbs.load(ctx, d.id, d.uri)?.asImageBitmap() } else null
    }
    val b = bmp
    if (b != null) {
        Box(Modifier.padding(top = 2.dp).size(width = 72.dp, height = 44.dp).clip(RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            Image(bitmap = b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                Ico("play", Color.White, 12.dp)
            }
        }
    } else {
        Ico(ft.first, Color(ft.second), 28.dp, Modifier.padding(top = 2.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DlRow(d: Item, selected: Boolean, onTap: () -> Unit, onLong: () -> Unit, onQuick: () -> Unit, onMenu: (String) -> Unit) {
    val p = LocalPal.current
    val ft = remember(d.name) { Fmt.fileType(d.name) }
    val pct = if (d.st == St.DONE) 1f else d.progress.coerceIn(0f, 1f)
    val barColor = when (d.st) {
        St.FAILED -> p.err
        St.PAUSED -> p.warn
        St.DONE -> p.ok
        else -> p.acc
    }
    val detail = when (d.st) {
        St.RUNNING ->
            if (d.size > 0L) Fmt.size(d.done) + " / " + Fmt.size(d.size) +
                (if (d.speed > 0L) " · " + Fmt.speed(d.speed) + " · " + Fmt.time((d.size - d.done) / d.speed) else "")
            else d.note
        St.PAUSED -> if (d.size > 0L) Fmt.size(d.done) + " / " + Fmt.size(d.size) + " · " + d.note else d.note
        St.DONE -> Fmt.size(d.size) + " · " + Fmt.date(d.time)
        else -> d.note
    }
    val quick = when (d.st) {
        St.RUNNING -> "pause"
        St.DONE -> "folder"
        St.FAILED -> if (Errors.needsBrowser(d.note)) "globe" else "play"
        else -> "play"
    }
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(if (selected) p.sel else Color.Transparent)
            .combinedClickable(onClick = onTap, onLongClick = onLong)
            .padding(start = 16.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RowIcon(d, ft)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(d.name, p.text, 13.5f, FontWeight.SemiBold, 1)
            T(d.host + " · " + Fmt.catLabel(d.cat) + " · " + Fmt.typeLabel(d.name), p.mute, 11.5f, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(2.dp)).background(p.line)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(pct).background(barColor))
                }
                Spacer(Modifier.width(8.dp))
                T((pct * 100).toInt().toString() + "%", p.text, 12f, modifier = Modifier.width(36.dp), align = TextAlign.End)
            }
            Spacer(Modifier.height(4.dp))
            T(detail, if (d.st == St.FAILED) p.err else p.mute, 11.5f, maxLines = 3)
        }
        Column(horizontalAlignment = Alignment.End) {
            StatusPill(d.st)
            Row {
                IconBtn(quick, onQuick, 34.dp)
                Box {
                    IconBtn("kebab", { open = true }, 34.dp)
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(p.card)) {
                        MenuRow("file", "Buka file", d.st == St.DONE, false) { open = false; onMenu("open_file") }
                        MenuRow("folder", "Buka folder", true, false) { open = false; onMenu("open_folder") }
                        MenuRow("pause", "Jeda", d.st == St.RUNNING || d.st == St.QUEUED, false) { open = false; onMenu("pause") }
                        MenuRow("play", "Lanjutkan", d.st == St.PAUSED || d.st == St.FAILED || d.st == St.QUEUED, false) { open = false; onMenu("resume") }
                        MenuRow("refresh", "Unduh ulang", d.st != St.RUNNING, false) { open = false; onMenu("redownload") }
                        MenuRow("globe", "Buka di browser SDM", d.st != St.DONE, false) { open = false; onMenu("browse") }
                        MenuRow("link", "Salin tautan", true, false) { open = false; onMenu("copy_link") }
                        if (d.st == St.FAILED) MenuRow("info", "Salin pesan galat", true, false) { open = false; onMenu("copy_err") }
                        MenuRow("trash", "Hapus", true, true) { open = false; onMenu("delete") }
                    }
                }
            }
        }
    }
}

private fun openItem(ctx: Context, it: Item) {
    val uri = it.uri
    if (it.st != St.DONE || uri == null) return
    if (!Storage.exists(ctx, uri)) {
        Toast.makeText(ctx, "File sudah dipindahkan atau dihapus", Toast.LENGTH_LONG).show()
        return
    }
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), Storage.mimeOf(it.name))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        Toast.makeText(ctx, "File ada di Download/SDM (tidak ada aplikasi pembuka)", Toast.LENGTH_LONG).show()
    }
}

fun openFolder(ctx: Context) {
    try {
        ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "Buka aplikasi File lalu folder Download/SDM", Toast.LENGTH_LONG).show()
    }
}

fun copyText(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("SDM", text))
}
