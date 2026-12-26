package org.valhallaos.launcher.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.R

/**
 * Near-black so the games bring the colour: the OLED panel turns the darkest
 * parts off. Panels are translucent and sit over the current game's own light.
 */
object ValhallaColors {
    val Background = Color(0xFF07090E)
    val Panel = Color(0x14FFFFFF)
    val PanelSelected = Color(0x2EFFFFFF)
    val OnSurface = Color(0xFFF4F6FB)
    val Muted = Color(0xFFB4BCCB)
    val Accent = Color(0xFF7CC7FF)
    val PlayGreen = Color(0xFF1C8A45)
    val PlayBright = Color(0xFF3DDC7F)
    val FocusBorder = Color(0xFFFFFFFF)
    val Warning = Color(0xFFFFC857)
}

@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: FontWeight) = Font(
    R.font.figtree, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

/** Figtree (SIL OFL 1.1, licence in assets). Missing glyphs fall back to Android's font. */
private val Figtree = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold)
        .map(::figtree),
)

private val ValhallaColorScheme = darkColorScheme(
    primary = ValhallaColors.Accent,
    onPrimary = ValhallaColors.Background,
    secondary = ValhallaColors.PlayGreen,
    background = ValhallaColors.Background,
    onBackground = ValhallaColors.OnSurface,
    surface = ValhallaColors.Background,
    onSurface = ValhallaColors.OnSurface,
    onSurfaceVariant = ValhallaColors.Muted,
)

@Composable
fun ValhallaLauncherTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ValhallaColorScheme) {
        CompositionLocalProvider(
            LocalTextStyle provides TextStyle(fontFamily = Figtree, fontSize = 15.sp, lineHeight = 20.sp),
            content = content,
        )
    }
}
