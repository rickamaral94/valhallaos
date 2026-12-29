package org.valhallaos.launcher.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset

/**
 * Keeps the launcher from leaving a mark on an OLED screen: the page moves a few
 * pixels every minute, and darkens when nobody touches it. It only lowers the
 * risk; it does not repair a mark that is already there. AYN's own version of
 * this is locked in the Portal's firmware (seen on 29/12/2026).
 *
 * It only runs with the launcher in front, never over a game. Main thread only.
 */
class ScreenCare internal constructor(context: Context) {

    private val prefs = context.getSharedPreferences("care", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var running = false

    var on by mutableStateOf(prefs.getBoolean("on", true))
        private set
    var dark by mutableStateOf(false)
        private set

    /** Where the page is drawn, in pixels. */
    var shift by mutableStateOf(IntOffset.Zero)
        private set

    private val darken = Runnable { dark = true }
    private val move = object : Runnable {
        override fun run() {
            shift = placeAt(SystemClock.elapsedRealtime())
            handler.postDelayed(this, STEP_MS)
        }
    }

    fun start() {
        running = true
        restart()
    }

    fun stop() {
        running = false
        restart()
    }

    fun toggle() {
        on = !on
        prefs.edit().putBoolean("on", on).apply()
        restart()
    }

    private fun restart() {
        handler.removeCallbacks(move)
        if (!on) shift = IntOffset.Zero
        if (on && running) move.run()
        touched()
    }

    /** Someone is there. True when the page was dark: that press only lights it. */
    fun touched(): Boolean {
        val was = dark
        dark = false
        handler.removeCallbacks(darken)
        if (on && running) handler.postDelayed(darken, DARK_MS)
        return was
    }

    companion object {
        const val STEP_MS = 60_000L
        const val DARK_MS = 30_000L // Android turns the Portal's screen off at 60 s
        const val REACH = 6

        private var instance: ScreenCare? = null

        fun of(context: Context): ScreenCare =
            instance ?: ScreenCare(context.applicationContext).also { instance = it }

        /** Along the edge of a square, [REACH] pixels to each side, 3 at a time. */
        internal fun placeAt(ms: Long): IntOffset {
            val side = 2 * REACH / 3
            val step = (ms / STEP_MS % (4 * side)).toInt()
            val along = step % side * 3 - REACH
            return when (step / side) {
                0 -> IntOffset(along, -REACH)
                1 -> IntOffset(REACH, along)
                2 -> IntOffset(-along, REACH)
                else -> IntOffset(-REACH, -along)
            }
        }
    }
}

/** Over everything; draws nothing while someone is using the launcher. */
@Composable
internal fun Dusk(care: ScreenCare) {
    val shade by animateFloatAsState(if (care.dark) .7f else 0f, tween(if (care.dark) 1_200 else 150), label = "dusk")
    if (shade > 0f) Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black, alpha = shade) }
}

@Composable
internal fun ScreenCareRow() {
    val context = LocalContext.current
    val care = remember { ScreenCare.of(context) }
    OptionRow(
        "Proteger a tela contra marcas", care::toggle, onOff(care.on),
        "Move o launcher alguns pontos por minuto e escurece depois de 30 s sem uso. Não age dentro dos jogos.",
    )
}
