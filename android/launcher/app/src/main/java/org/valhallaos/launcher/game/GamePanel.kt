package org.valhallaos.launcher.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.delay
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.supervisor.Meters
import org.valhallaos.launcher.ui.Ice
import org.valhallaos.launcher.ui.Meter
import org.valhallaos.launcher.ui.Reading
import org.valhallaos.launcher.ui.Sky
import org.valhallaos.launcher.ui.tap
import org.valhallaos.launcher.ui.theme.ValhallaColors
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme
import java.util.Locale
import kotlin.math.roundToInt

/** Memory in bytes. */
data class Ram(val used: Long, val total: Long)

class GameReading(val meters: Meters?, val battery: Battery?, val ram: Ram?)

/** The small bar at the right edge of the game: a tap or a pull opens the panel. */
class PanelHandle(context: Context, private val open: () -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x9977EBD5.toInt() }

    init {
        contentDescription = "Abrir menu do jogo"
        setOnClickListener { open() }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        // A pull from here is ours, not Android's "back".
        systemGestureExclusionRects = listOf(Rect(0, 0, width, height))
    }

    override fun onDraw(canvas: Canvas) {
        val y = height / 2f
        canvas.drawRoundRect(width - 9 * dp, y - 23 * dp, width - 5 * dp, y + 23 * dp, 2 * dp, 2 * dp, paint)
    }

    private var from = 0f
    private var opened = false

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                from = event.rawX
                opened = false
            }
            MotionEvent.ACTION_MOVE -> if (!opened && from - event.rawX > 20 * dp) {
                opened = true
                open()
            }
            MotionEvent.ACTION_UP -> if (!opened) performClick()
        }
        return true
    }
}

/** What Compose expects from an activity, for a window that has none. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = saved.savedStateRegistry

    fun start() {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun end() {
        registry.currentState = Lifecycle.State.DESTROYED
    }
}

/** The panel's window content. It only measures while it is on screen. */
class GamePanelView(
    context: Context,
    read: suspend () -> GameReading,
    hud: () -> HudMode,
    nextHud: () -> Unit,
    placeTouches: (() -> Unit)?,
    close: () -> Unit,
) {
    private val owner = OverlayOwner()
    val view = ComposeView(context).apply {
        setViewTreeLifecycleOwner(owner)
        setViewTreeSavedStateRegistryOwner(owner)
        owner.start()
        setContent {
            ValhallaLauncherTheme { GamePanel(read, hud(), nextHud, placeTouches, close) }
        }
    }

    fun end() = owner.end()
}

@Composable
internal fun GamePanel(
    read: suspend () -> GameReading,
    hud: HudMode,
    nextHud: () -> Unit,
    placeTouches: (() -> Unit)?,
    close: () -> Unit,
) {
    var now by remember { mutableStateOf<GameReading?>(null) }
    val onClose by rememberUpdatedState(close)
    LaunchedEffect(Unit) {
        while (true) {
            now = read()
            delay(READ_MS)
        }
    }
    val meters = now?.meters
    val battery = now?.battery
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xF0123039), Color(0xF00A1220), Color(0xF0091322))))
            .pointerInput(Unit) {
                var drag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f }, onDragEnd = { if (drag > 40.dp.toPx()) onClose() },
                ) { _, dx -> drag += dx }
            }
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("No jogo", Modifier.weight(1f), fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            Text(
                "Fechar",
                Modifier.tap("Fechar menu do jogo", close).background(Color(0x20FFFFFF), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                color = Color.White, fontSize = 13.sp,
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                meters?.fps?.let { decimal(it) } ?: MISSING,
                fontSize = 46.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, color = Ice,
            )
            Text("FPS na tela", Modifier.padding(start = 10.dp, bottom = 8.dp), color = ValhallaColors.Muted, fontSize = 13.sp)
        }
        Column(
            Modifier.fillMaxWidth().background(Color(0x66101927), RoundedCornerShape(16.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Meter(
                "GPU", listOfNotNull(meters?.gpuBusy?.let { "$it%" }, meters?.gpuMhz?.let { "$it MHz" }).joined(),
                meters?.gpuBusy?.div(100f), Sky,
            )
            Meter("CPU principal", meters?.cpuMhz?.let { "$it MHz" } ?: MISSING, meters?.cpuMhz?.div(CPU_TOP_MHZ), Ice)
            val ram = now?.ram
            Meter(
                "RAM em uso", ram?.let { "${decimal(it.used / GIB)} / ${decimal(it.total / GIB)} GiB" } ?: MISSING,
                ram?.let { it.used.toFloat() / it.total }, Color(0xFFC9ABFF),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Reading("CPU", meters?.cpuC?.let { "$it °C" })
            Reading("GPU", meters?.gpuC?.let { "$it °C" })
            Reading("Bateria", battery?.let { "${it.celsius.roundToInt()} °C" })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bateria", Modifier.weight(1f), color = ValhallaColors.Muted, fontSize = 14.sp)
            Text(
                listOfNotNull(battery?.let { "${it.percent}%" }, battery?.watts?.let { "${decimal(it)} W" }).joined(),
                color = Color.White, fontWeight = FontWeight.Bold,
            )
        }
        val shown = when (hud) {
            HudMode.OFF -> "desligado"
            HudMode.SIMPLE -> "simples"
            HudMode.FULL -> "completo"
        }
        Action("Números sobre o jogo: $shown", nextHud)
        placeTouches?.let { Action("Posicionar toques", it) }
    }
}

@Composable
private fun Action(label: String, action: () -> Unit) {
    Text(
        label,
        Modifier.fillMaxWidth().tap(label, action).background(Color(0x1FFFFFFF), RoundedCornerShape(12.dp)).padding(13.dp),
        color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
    )
}

private fun List<String>.joined() = if (isEmpty()) MISSING else joinToString("  ·  ")

private fun decimal(value: Double) = String.format(Locale.forLanguageTag("pt-BR"), "%.1f", value)

private const val READ_MS = 1_000L
private const val GIB = 1_073_741_824.0
private const val CPU_TOP_MHZ = 3_187f // the prime core's stock ceiling
private const val MISSING = "—"
