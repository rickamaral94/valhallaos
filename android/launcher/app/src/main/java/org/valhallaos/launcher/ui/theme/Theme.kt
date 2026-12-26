package org.valhallaos.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** SteamOS/Big Picture direction from docs/frontend.md: deep navy, green play. */
object ValhallaColors {
    val Background = Color(0xFF0B1220)
    val Surface = Color(0xFF16213A)
    val SurfaceVariant = Color(0xFF1E2C4D)
    val OnSurface = Color(0xFFE8EEF9)
    val Muted = Color(0xFF9FB0CC)
    val Accent = Color(0xFF3FA9F5)
    val PlayGreen = Color(0xFF5CB85C)
    val FocusBorder = Color(0xFFFFFFFF)
    val Warning = Color(0xFFF0B429)
}

private val ValhallaColorScheme = darkColorScheme(
    primary = ValhallaColors.Accent,
    onPrimary = Color.White,
    secondary = ValhallaColors.PlayGreen,
    background = ValhallaColors.Background,
    onBackground = ValhallaColors.OnSurface,
    surface = ValhallaColors.Surface,
    onSurface = ValhallaColors.OnSurface,
    surfaceVariant = ValhallaColors.SurfaceVariant,
    onSurfaceVariant = ValhallaColors.Muted,
)

@Composable
fun ValhallaLauncherTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ValhallaColorScheme, content = content)
}
