package org.valhallaos.launcher.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.random.Random

/** A static scene for the empty library and games without landscape art. */
@Composable
internal fun Fjord(accent: Color) {
    Box(Modifier.fillMaxSize().drawWithCache {
        val scene = fjordScene(size, accent)
        onDrawBehind { scene() }
    })
}

/** Everything that does not change is worked out once; the result only draws. */
internal fun fjordScene(size: Size, accent: Color): DrawScope.() -> Unit {
    val w = size.width
    val h = size.height
    val moon = Offset(w * 0.77f, h * 0.36f)
    val sky = Brush.verticalGradient(
        0f to Color(0xFF071029), 0.48f to accent, 0.66f to Color(0xFFFFCAA4), 1f to Color(0xFF18203A),
    )
    val halo = Brush.radialGradient(listOf(Color(0x99FFF6CB), Color.Transparent), moon, h * 0.49f)
    val rng = Random(832)
    val stars = List(72) { Offset(rng.nextFloat() * w, rng.nextFloat() * h * 0.39f) }
    fun ridge(vararg peaks: Float) = Path().apply {
        moveTo(0f, h)
        for (i in 0..100) {
            val x = i / 100f
            val p = x * (peaks.size - 1)
            val j = p.toInt().coerceAtMost(peaks.size - 2)
            val y = peaks[j] + (peaks[j + 1] - peaks[j]) * (p - j)
            lineTo(x * w, (y + rng.nextFloat() * 0.025f) * h)
        }
        lineTo(w, h)
        close()
    }
    val far = ridge(.5f, .36f, .52f, .38f, .5f, .26f, .48f, .39f, .55f, .45f, .51f)
    val mid = ridge(.6f, .4f, .67f, .46f, .57f, .33f, .54f, .67f, .58f, .34f)
    val shore = ridge(.3f, .37f, .65f, .49f, .59f, .72f, .84f, .93f, .83f, .66f, .49f)
    val water = Brush.verticalGradient(listOf(Color(0xFF96BDD0), Color(0xFF0E1831)), .69f * h, h)
    val ripples = List(38) {
        val y = rng.nextFloat()
        Offset(moon.x + (rng.nextFloat() - .5f) * w * (.03f + .12f * y), (.69f + .27f * y) * h)
    }
    return {
        drawRect(sky)
        stars.forEach { drawCircle(Color(0x99FFFFFF), h * .002f, it) }
        drawCircle(halo, h * .49f, moon)
        drawCircle(Color(0xFFFFF4D7), h * .13f, moon)
        drawPath(far, Color(0xA547547C))
        drawPath(mid, Color(0xFF223453))
        drawRect(water, topLeft = Offset(0f, .69f * h))
        ripples.forEach { drawLine(Color(0x95FFF0CA), it, it + Offset(w * .021f, 0f), h * .004f) }
        drawPath(shore, Color(0xFF091329))
    }
}
