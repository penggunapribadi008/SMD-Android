package app.sdm.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Palet yang sama dengan versi PC (abu hangat netral; aksen = warna tinta). */
class Pal(
    val dark: Boolean,
    val bg: Color, val side: Color, val card: Color,
    val text: Color, val mute: Color, val line: Color,
    val acc: Color, val onAcc: Color, val sel: Color, val hover: Color,
    val ok: Color, val err: Color, val warn: Color,
    val fld: Color, val fln: Color,
)

val LightPal = Pal(
    false,
    Color(0xFFFAFAF9), Color(0xFFF2F2F0), Color(0xFFFFFFFF),
    Color(0xFF1D1D1B), Color(0xFF75756E), Color(0xFFE3E3DF),
    Color(0xFF1D1D1B), Color(0xFFFAFAF9), Color(0xFFEBEBE7), Color(0x0D1D1D1B),
    Color(0xFF12A150), Color(0xFFD92D20), Color(0xFFB45309),
    Color(0xFFF1F1EE), Color(0xFFD9D9D4),
)

val DarkPal = Pal(
    true,
    Color(0xFF171717), Color(0xFF1E1E1D), Color(0xFF1E1E1D),
    Color(0xFFECECEA), Color(0xFF8F8F8A), Color(0xFF2E2E2C),
    Color(0xFFECECEA), Color(0xFF171717), Color(0xFF2A2A28), Color(0x12FFFFFF),
    Color(0xFF4ADE80), Color(0xFFFF7B72), Color(0xFFFBBF24),
    Color(0xFF202020), Color(0xFF343432),
)

val LocalPal = staticCompositionLocalOf { LightPal }

/** Berlangganan perubahan Store/Prefs; baca `.value` di komposisi supaya layar ikut diperbarui. */
@Composable
fun rememberStoreTick(): State<Int> {
    val s = remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val l: () -> Unit = { s.intValue = s.intValue + 1 }
        Store.addListener(l)
        onDispose { Store.removeListener(l) }
    }
    return s
}

@Composable
fun T(
    text: String, color: Color, size: Float = 13f, weight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE, modifier: Modifier = Modifier, align: TextAlign? = null,
) {
    Text(
        text = text, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = align,
    )
}

/** Ikon garis dari ikon PC (res/drawable/ic_*.xml), diwarnai sesuai tema. */
@Composable
fun Ico(name: String, tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val id = remember(name) { ctx.resources.getIdentifier("ic_" + name.replace('-', '_'), "drawable", ctx.packageName) }
    if (id != 0) Icon(painter = painterResource(id), contentDescription = null, modifier = modifier.size(size), tint = tint)
}

@Composable
fun IconBtn(icon: String, onClick: () -> Unit, size: Dp = 36.dp, tint: Color? = null, enabled: Boolean = true) {
    val p = LocalPal.current
    Box(
        Modifier.size(size).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(6.dp)).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ico(icon, tint ?: p.text, 18.dp) }
}

/** Tombol bulat kecil seperti di toolbar PC (primer = warna tinta penuh). */
@Composable
fun RoundBtn(icon: String, onClick: () -> Unit, primary: Boolean = false, enabled: Boolean = true, size: Dp = 38.dp) {
    val p = LocalPal.current
    Box(
        Modifier.size(size).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(6.dp))
            .background(if (primary) p.acc else p.side).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ico(icon, if (primary) p.onAcc else p.text, 18.dp) }
}

@Composable
fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier.height(34.dp).clip(shape).background(if (on) p.acc else p.side)
            .border(BorderStroke(1.dp, if (on) p.acc else p.line), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { T(label, if (on) p.onAcc else p.text, 12f, maxLines = 1) }
}

@Composable
fun SegRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, label -> Chip(label, i == selected) { onSelect(i) } }
    }
}

@Composable
fun HLine() {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
}

@Composable
fun SectionLabel(text: String) {
    val p = LocalPal.current
    T(text, p.mute, 11f, FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp))
}
