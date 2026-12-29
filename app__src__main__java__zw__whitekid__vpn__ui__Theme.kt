package zw.whitekid.vpn.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Whitekid v3: deep midnight surfaces, one electric-blue accent, and colour only ever means state:
// green = protected, amber = working, red = problem.
/** Light / dark switch. wkThemeMode: 0 = follow the phone, 1 = light, 2 = dark (saved in Store.themeMode). */
val wkThemeMode = mutableIntStateOf(0)
private val wkLightState = mutableStateOf(false)

val WkBg: Color get() = if (wkLightState.value) Color(0xFFF3F6FC) else Color(0xFF060A13)
val WkCard: Color get() = if (wkLightState.value) Color(0xFFFFFFFF) else Color(0xFF0E1524)
val WkCard2: Color get() = if (wkLightState.value) Color(0xFFE8EEF9) else Color(0xFF141D31)
val WkLine: Color get() = if (wkLightState.value) Color(0xFFD3DBEA) else Color(0xFF1E2942)
val WkText: Color get() = if (wkLightState.value) Color(0xFF0D1424) else Color(0xFFEAF0FF)
val WkMuted: Color get() = if (wkLightState.value) Color(0xFF5A6783) else Color(0xFF8793B0)
val wkAccentIndex = mutableIntStateOf(0)
val WK_THEMES = listOf("Blue", "WhatsApp", "Violet", "Sunset", "Rose")
private val accentsDark = listOf(0xFF4C8DFF, 0xFF25D366, 0xFF9B7BFF, 0xFFFF8A3D, 0xFFFF5FA2)
private val accentsLight = listOf(0xFF2563EB, 0xFF128C4A, 0xFF6D45E8, 0xFFD9600A, 0xFFD6337A)
val WkAccent: Color get() = Color((if (wkLightState.value) accentsLight else accentsDark)[wkAccentIndex.intValue.coerceIn(0, 4)])
val WkOk: Color get() = if (wkLightState.value) Color(0xFF0E9F6E) else Color(0xFF2EE6A6)
val WkWarn: Color get() = if (wkLightState.value) Color(0xFFC77700) else Color(0xFFFFB84D)
val WkRed: Color get() = if (wkLightState.value) Color(0xFFD6334C) else Color(0xFFFF5C73)

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

@Composable
fun WkTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    val sysDark = isSystemInDarkTheme()
    val dark = when (wkThemeMode.intValue) { 1 -> false; 2 -> true; else -> sysDark }
    wkLightState.value = !dark
    val bar = WkBg.toArgb()
    SideEffect {
        val w = view.context.findActivity()?.window ?: return@SideEffect
        w.statusBarColor = bar; w.navigationBarColor = bar
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
        }
    }
    val shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp))
    MaterialTheme(
        shapes = shapes,
        colorScheme = if (dark) darkColorScheme(
            primary = WkAccent, onPrimary = Color.White, secondary = WkOk, background = WkBg, surface = WkCard,
            onBackground = WkText, onSurface = WkText, surfaceVariant = WkCard2, onSurfaceVariant = WkMuted,
            outline = WkLine, error = WkRed
        ) else lightColorScheme(
            primary = WkAccent, onPrimary = Color.White, secondary = WkOk, background = WkBg, surface = WkCard,
            onBackground = WkText, onSurface = WkText, surfaceVariant = WkCard2, onSurfaceVariant = WkMuted,
            outline = WkLine, error = WkRed
        ),
        content = content
    )
}
