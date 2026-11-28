package app.sdm.android

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONTokener

/** Calon unduhan yang ditemukan di halaman. type: "stream" (HLS/DASH), "file" (video langsung), "audio". */
class Cand(val url: String, val type: String, val label: String)

object Sniff {
    private val BAD = listOf("doubleclick", "googlesyndication", "adservice", "/ads/", "analytics", "imasdk")
    private val VIDEO = listOf(".mp4", ".webm", ".mkv", ".mov", ".m4v", ".flv", ".3gp")
    private val AUDIO = listOf(".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac")

    private val NOT_MEDIA = listOf(".js", ".css", ".png", ".jpg", ".jpeg", ".gif", ".svg", ".webp", ".ico", ".woff", ".woff2", ".ttf", ".json", ".html", ".htm", ".map", ".vtt", ".srt")

    /** Pemutar video meminta media dengan header Range; ini penanda kuat walau alamatnya tidak berakhiran .mp4. */
    fun isMediaRange(url: String): Boolean {
        if (!url.startsWith("http")) return false
        val low = url.lowercase()
        if (BAD.any { low.contains(it) }) return false
        val path = low.substringBefore('?').substringBefore('#')
        return NOT_MEDIA.none { path.endsWith(it) }
    }

    fun classify(url: String): String? {
        if (!url.startsWith("http")) return null
        val low = url.lowercase()
        if (BAD.any { low.contains(it) }) return null
        val path = low.substringBefore('?').substringBefore('#')
        return when {
            path.contains(".m3u8") || path.endsWith(".mpd") -> "stream"
            VIDEO.any { path.endsWith(it) } -> "file"
            AUDIO.any { path.endsWith(it) } -> "audio"
            else -> null
        }
    }

    fun typeText(c: Cand): String {
        val path = c.url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") -> "Stream HLS"
            path.endsWith(".mpd") -> "Stream DASH"
            c.type == "audio" -> if (Fmt.typeLabel(path) == "—") "Audio" else "Audio " + Fmt.typeLabel(path)
            else -> if (Fmt.typeLabel(path) == "—") "Video" else "Video " + Fmt.typeLabel(path)
        }
    }
}

fun normalizeUrl(s: String): String {
    val t = s.trim()
    if (t.isEmpty()) return "https://www.google.com"
    if (t.startsWith("http://") || t.startsWith("https://")) return t
    if (t.contains(' ') || !t.contains('.')) return "https://www.google.com/search?q=" + Uri.encode(t)
    return "https://$t"
}

private const val JS_FIND = "(function(){var o=[];function a(u){if(u&&/^https?:/.test(u)&&o.indexOf(u)<0)o.push(u)}" +
    "function scan(d){try{d.querySelectorAll('video,audio,source').forEach(function(e){a(e.currentSrc);a(e.src)});" +
    "var p=d.defaultView.performance.getEntriesByType('resource');" +
    "for(var i=0;i<p.length;i++){if(p[i].initiatorType==='video'||p[i].initiatorType==='audio')a(p[i].name)}" +
    "d.querySelectorAll('iframe').forEach(function(f){try{scan(f.contentDocument)}catch(x){}})}catch(x){}}" +
    "scan(document);return JSON.stringify(o)})()"

private const val JS_POSTER = "(function(){var v=document.querySelector('video');var p=(v&&v.poster)?v.poster:'';" +
    "if(!p){var m=document.querySelector('meta[property=\"og:image\"]');if(m)p=m.content}return p||''})()"

class Det(val cand: Cand?, val poster: String, val title: String)

private const val JS_PAUSE = "document.querySelectorAll('video,audio').forEach(function(v){try{v.pause()}catch(e){}})"

/**
 * Penampung Browser SDM: WebView dan state-nya hidup selama aplikasi terbuka, jadi pindah layar
 * (ke daftar, Pengaturan, dll.) lalu kembali TIDAK memuat ulang halaman, posisi dan riwayat tetap.
 */
class BrowserHolder {
    var web: WebView? = null
    var addr by mutableStateOf("")
    var pageUrl by mutableStateOf("")
    var progress by mutableStateOf(0)
    var canBack by mutableStateOf(false)
    var canFwd by mutableStateOf(false)
    val found = mutableStateListOf<Cand>()
    var origin = ""           // tautan awal yang diminta (untuk membersihkan item gagal setelah berhasil)
    private val main = Handler(Looper.getMainLooper())

    /** Buka browser: bila WebView sudah ada, dipakai ulang. initial kosong = tetap di halaman terakhir. */
    fun open(ctx: Context, initial: String): WebView {
        val existing = web
        if (existing == null) {
            val w = build(ctx)
            web = w
            origin = initial
            w.loadUrl(normalizeUrl(initial))
            return w
        }
        if (initial.isNotBlank()) {
            origin = initial
            existing.loadUrl(normalizeUrl(initial))
        }
        return existing
    }

    fun destroy() {
        try { web?.stopLoading(); web?.destroy() } catch (e: Exception) { }
        web = null
    }

    fun addFromJs(r: String?) {
        try {
            val s = JSONTokener(r ?: "").nextValue() as? String ?: return
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val u = arr.getString(i)
                val t = Sniff.classify(u) ?: if (u.startsWith("http")) "file" else null
                if (t != null && found.none { it.url == u } && found.size < 30) found.add(Cand(u, t, Dl.guessName(u)))
            }
        } catch (e: Exception) { }
    }

    private fun build(ctx: Context): WebView {
        val w = WebView(ctx)
        w.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.userAgentString = Http.UA
        w.settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val u = request?.url?.toString()
                if (u != null) {
                    val hasRange = request.requestHeaders.keys.any { it.equals("Range", true) } && request.method == "GET"
                    val t = Sniff.classify(u) ?: (if (hasRange && Sniff.isMediaRange(u)) "file" else null)
                    if (t != null) {
                        main.post {
                            if (found.none { it.url == u } && found.size < 30) found.add(Cand(u, t, Dl.guessName(u)))
                        }
                    }
                }
                return null
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val s = request?.url?.scheme ?: ""
                return !(s == "http" || s == "https")   // abaikan intent:, market:, dll.
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                found.clear()
                if (url != null) { addr = url; pageUrl = url }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                canBack = view?.canGoBack() ?: false
                canFwd = view?.canGoForward() ?: false
                if (url != null) { addr = url; pageUrl = url }
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
        }
        // tombol unduh di situs (zip, apk, pdf, dll.) diambil alih SDM, lengkap dengan Referer + cookie halaman
        w.setDownloadListener(DownloadListener { u, _, _, _, _ ->
            if (u.startsWith("http")) {
                Dl.add(ctx, u, Kind.FILE, Mode.VIDEO, Prefs.height, pageUrl, Prefs.abr, origin)
                Toast.makeText(ctx, "Unduhan dimulai di SDM", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(ctx, "Jenis unduhan ini belum didukung", Toast.LENGTH_LONG).show()
            }
        })
        return w
    }
}

/**
 * Browser SDM: buka halaman, putar video, lalu unduh — untuk video yang tidak punya tombol Bagikan.
 * Mendeteksi alamat media (HLS/DASH/MP4/MP3) dari lalu lintas halaman, seperti ekstensi IDM di PC.
 */
@Composable
fun BrowserScreen(h: BrowserHolder, initial: String, onLoaded: () -> Unit, onBack: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val w = remember { h.open(ctx, initial) }
    var sheet by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Det?>(null) }

    // permintaan alamat baru saat browser sudah terbuka (mis. dari modal Bagikan) tetap dimuat; masuk biasa tidak memuat ulang
    var entry by remember { mutableStateOf(initial) }
    LaunchedEffect(initial) {
        if (initial.isNotBlank() && initial != entry) h.open(ctx, initial)
        entry = ""
        onLoaded()
    }
    BackHandler { if (w.canGoBack()) w.goBack() else onBack() }
    DisposableEffect(Unit) {
        w.onResume()
        // keluar dari layar ini: video dijeda, tapi halaman dan riwayatnya tetap
        onDispose {
            try { w.evaluateJavascript(JS_PAUSE, null); w.onPause() } catch (e: Exception) { }
        }
    }
    // video yang diputar lewat <video src=...> (bukan lewat jaringan yang terdeteksi)
    LaunchedEffect(Unit) {
        while (true) {
            delay(2500)
            w.evaluateJavascript(JS_FIND) { r -> h.addFromJs(r) }
        }
    }

    Column(Modifier.fillMaxSize().background(p.bg)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn("close", onBack, 40.dp)
            Row(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(4.dp)).background(p.side).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico("globe", p.mute, 16.dp)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (h.addr.isEmpty()) T("Cari atau ketik alamat situs…", p.mute, 13f, maxLines = 1)
                    BasicTextField(
                        value = h.addr, onValueChange = { h.addr = it }, singleLine = true,
                        textStyle = TextStyle(color = p.text, fontSize = 13.sp), cursorBrush = SolidColor(p.acc),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri),
                        keyboardActions = KeyboardActions(onGo = { w.loadUrl(normalizeUrl(h.addr)) }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            IconBtn("refresh", { w.reload() }, 40.dp)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(p.line)) {
            if (h.progress in 1..99) Box(Modifier.fillMaxHeight().fillMaxWidth(h.progress / 100f).background(p.acc))
        }

        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { _ ->
                (w.parent as? ViewGroup)?.removeView(w)   // dipakai ulang: lepas dari layar sebelumnya
                w
            },
        )

        if (h.found.isNotEmpty() && !sheet) {
            Row(
                Modifier.fillMaxWidth().background(p.acc).clickable { sheet = true }.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Ico("download", p.onAcc, 18.dp)
                Spacer(Modifier.width(10.dp))
                T("Video terdeteksi (" + h.found.size + ") — ketuk untuk mengunduh", p.onAcc, 13f, FontWeight.SemiBold, 1, Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth().background(p.side).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn("back", { w.goBack() }, 40.dp, enabled = h.canBack)
            IconBtn("forward", { w.goForward() }, 40.dp, enabled = h.canFwd)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.height(40.dp).clip(RoundedCornerShape(6.dp)).background(if (h.found.isNotEmpty()) p.acc else p.card)
                    .border(BorderStroke(1.dp, if (h.found.isNotEmpty()) p.acc else p.line), RoundedCornerShape(6.dp))
                    .clickable { sheet = true }.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (h.found.isNotEmpty()) p.onAcc else p.text
                Ico("download", fg, 18.dp)
                Spacer(Modifier.width(8.dp))
                T(if (h.found.isEmpty()) "Unduh" else "Unduh (" + h.found.size + ")", fg, 13f, FontWeight.SemiBold, 1)
            }
        }
    }

    if (sheet) {
        BrowserSheet(h.pageUrl, h.found.toList(), onDismiss = { sheet = false }, onSelect = { c ->
            w.evaluateJavascript(JS_POSTER) { r ->
                val poster = try { JSONTokener(r ?: "").nextValue() as? String } catch (e: Exception) { null } ?: ""
                detail = Det(c, poster, w.title ?: "")
                sheet = false
            }
        })
    }
    val dt = detail
    if (dt != null) {
        BrowserDetail(dt, h.pageUrl, onDismiss = { detail = null }, onStart = { mode, ht, a, custom, thumb ->
            val c = dt.cand
            val ref = h.pageUrl
            if (c == null || c.type == "stream") {
                Dl.add(ctx, c?.url ?: h.pageUrl, Kind.MEDIA, mode, ht, ref, a, h.origin, custom, thumb)
            } else {
                Dl.add(ctx, c.url, Kind.FILE, Mode.VIDEO, ht, ref, a, h.origin, custom, thumb)
            }
            Prefs.mode = mode
            Prefs.height = ht
            Prefs.abr = a
            Toast.makeText(ctx, "Unduhan dimulai", Toast.LENGTH_SHORT).show()
            detail = null
        })
    }
}

/** Daftar video yang terdeteksi; ketuk salah satu untuk melihat pratinjau, mengganti nama, lalu mengunduh. */
@Composable
private fun BrowserSheet(pageUrl: String, list: List<Cand>, onDismiss: () -> Unit, onSelect: (Cand?) -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(6.dp)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth().clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            T("Unduh dari halaman ini", p.text, 16f, FontWeight.Bold)
            T("Putar video untuk mendeteksi", p.mute, 12f)
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in list) {
                    CandRow(if (c.type == "audio") "t-audio" else "t-video", c.label, Sniff.typeText(c) + " · " + Dl.host(c.url)) { onSelect(c) }
                }
                if (list.isEmpty()) {
                    T("Belum ada video terdeteksi. Tutup, putar videonya, lalu buka lagi.", p.text, 12f, modifier = Modifier.padding(vertical = 4.dp))
                }
                // opsi halaman hanya untuk situs video yang pasti dikenal yt-dlp (YouTube, TikTok, dll.)
                if (Dl.isMediaUrl(pageUrl)) {
                    CandRow("t-video", "Halaman ini", Dl.host(pageUrl)) { onSelect(null) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { DlgBtn("Tutup", false, onClick = onDismiss) }
        }
    }
}

/** Langkah terakhir: pratinjau (poster/frame video), nama file yang bisa diganti, pilihan Video/Audio untuk stream. */
@Composable
private fun BrowserDetail(d: Det, pageUrl: String, onDismiss: () -> Unit, onStart: (Mode, Int, Int, String, Bitmap?) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val c = d.cand
    val target = c?.url ?: pageUrl
    val streamLike = c == null || c.type == "stream"
    var audio by remember { mutableStateOf(Prefs.mode == Mode.AUDIO) }
    var height by remember { mutableStateOf(Prefs.height) }
    var abr by remember { mutableStateOf(Prefs.abr) }
    var edited by remember { mutableStateOf<String?>(null) }
    var pv by remember { mutableStateOf<Preview?>(null) }
    var loading by remember { mutableStateOf(true) }
    val shape = RoundedCornerShape(6.dp)

    LaunchedEffect(target) {
        loading = true
        pv = withContext(Dispatchers.IO) {
            var b: Bitmap? = null
            var title = d.title
            if (d.poster.isNotBlank()) b = Previews.fetchBitmap(d.poster, pageUrl)
            if (b == null && c == null) {
                val m = Previews.forMedia(ctx, pageUrl, pageUrl)
                if (m != null) { b = m.thumb; if (m.title.isNotBlank()) title = m.title }
            }
            if (b == null && c != null) b = Previews.forVideoFile(c.url, pageUrl)?.thumb
            Preview(title, b)
        }
        loading = false
    }

    val titleName = Fmt.sanitize(pv?.title ?: d.title).take(100).let { if ((pv?.title ?: d.title).isBlank()) "" else it }
    val fallback = if (c != null) c.label else Dl.guessName(pageUrl)
    val shown = edited ?: (if (titleName.isNotBlank()) titleName else fallback)
    val urlExt = if (c != null) Fmt.ext(c.url.substringBefore('?').substringBefore('#')) else ""
    val suffix = if (streamLike) (if (audio) ".mp3" else ".mp4") else (if (urlExt.isNotEmpty() && urlExt.length <= 5) ".$urlExt" else "")

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).fillMaxWidth().heightIn(max = 640.dp).clip(shape).background(p.card).border(BorderStroke(1.dp, p.line), shape)
                .verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            T("Unduh video", p.text, 16f, FontWeight.Bold)
            PreviewRow(pv?.thumb, loading, shown, Dl.host(target))
            NameField(shown, { edited = it }, suffix)
            if (streamLike) MediaChoice(audio, { audio = it }, height, { height = it }, abr, { abr = it })
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                DlgBtn("Batal", false, onClick = onDismiss)
                DlgBtn("Unduh", true) {
                    val custom = edited?.trim() ?: titleName
                    onStart(if (audio) Mode.AUDIO else Mode.VIDEO, height, abr, custom, pv?.thumb)
                }
            }
        }
    }
}

@Composable
private fun CandRow(icon: String, title: String, sub: String, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(p.fld).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ico(icon, if (icon == "t-audio") Color(0xFF14B8A6) else Color(0xFFEC4899), 26.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(title, p.text, 13f, FontWeight.SemiBold, 1)
            T(sub, p.mute, 11.5f, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Ico("download", p.acc, 18.dp)
    }
}
