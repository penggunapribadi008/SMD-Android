package app.sdm.android

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Tema aplikasi (palet PC + mode terang/gelap/ikut sistem). Dipakai layar utama dan modal Bagikan. */
@Composable
fun SdmTheme(applyBars: Boolean, content: @Composable () -> Unit) {
    val tick = rememberStoreTick()
    val sysDark = isSystemInDarkTheme()
    val dark = remember(tick.value, sysDark) {
        when (Prefs.theme) {
            1 -> false
            2 -> true
            else -> sysDark
        }
    }
    val pal = if (dark) DarkPal else LightPal
    val view = LocalView.current
    if (applyBars) {
        SideEffect {
            val w = (view.context as? Activity)?.window
            if (w != null) {
                w.statusBarColor = pal.bg.toArgb()
                w.navigationBarColor = pal.bg.toArgb()
                val c = WindowCompat.getInsetsController(w, view)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val scheme = if (dark) {
        darkColorScheme(primary = pal.acc, onPrimary = pal.onAcc, background = pal.bg, surface = pal.bg, onSurface = pal.text)
    } else {
        lightColorScheme(primary = pal.acc, onPrimary = pal.onAcc, background = pal.bg, surface = pal.bg, onSurface = pal.text)
    }
    CompositionLocalProvider(LocalPal provides pal) {
        MaterialTheme(colorScheme = scheme) { content() }
    }
}
