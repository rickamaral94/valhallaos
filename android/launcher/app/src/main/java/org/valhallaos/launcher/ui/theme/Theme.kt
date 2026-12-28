package org.valhallaos.launcher.ui.theme

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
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
 * Deep navy with flat, square panels: the covers bring the colour. Teal always
 * means "here": the row under the controller, the open tab, the main button.
 */
object ValhallaColors {
    val Background = Color(0xFF040D18)
    val Panel = Color(0xD9102438)
    val PanelSelected = Color(0xFF0082A0)
    val OnSurface = Color(0xFFF4F6FB)
    val Muted = Color(0xFFA9BDCE)
    val Accent = Color(0xFF6FE6F2)
    val PlayGreen = Color(0xFF0C8597)
    val PlayBright = Color(0xFF55E6CE)
    val FocusBorder = Color(0xFFFFFFFF)
    val Warning = Color(0xFFFFC857)
}

/** The details in colour: the same as the sticks' lights, when they are on. */
val LocalAccent = compositionLocalOf { ValhallaColors.Accent }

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
