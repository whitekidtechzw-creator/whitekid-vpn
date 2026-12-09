package zw.whitekid.vpn.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

// Whitekid v3: deep midnight surfaces, one electric-blue accent, and colour only ever means state:
// green = protected, amber = working, red = problem.
val WkBg = Color(0xFF060A13)
val WkCard = Color(0xFF0E1524)
val WkCard2 = Color(0xFF141D31)
val WkLine = Color(0xFF1E2942)
val WkText = Color(0xFFEAF0FF)
val WkMuted = Color(0xFF8793B0)
val WkAccent = Color(0xFF4C8DFF)
val WkOk = Color(0xFF2EE6A6)
val WkWarn = Color(0xFFFFB84D)
val WkRed = Color(0xFFFF5C73)

fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

@Composable
fun WkTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    val bar = WkBg.toArgb()
    SideEffect {
        val w = view.context.findActivity()?.window ?: return@SideEffect
        w.statusBarColor = bar; w.navigationBarColor = bar
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false
        }
    }
    MaterialTheme(
        shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp)),
        colorScheme = darkColorScheme(
            primary = WkAccent, onPrimary = Color.White, secondary = WkOk, background = WkBg, surface = WkCard,
            onBackground = WkText, onSurface = WkText, surfaceVariant = WkCard2, onSurfaceVariant = WkMuted,
            outline = WkLine, error = WkRed
        ),
        content = content
    )
}
