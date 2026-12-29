package org.valhallaos.launcher.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.model.VendorFan
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.ui.theme.ValhallaColors
import java.util.Locale
import kotlin.math.roundToInt

internal val Ice = Color(0xFF48EBD0)
internal val Sky = Color(0xFF4AA8FF)
internal val Violet = Color(0xFFCB9BFF)
private const val Missing = "—"

internal data class Sample(
    val used: Long? = null, val total: Long? = null, val battery: Int? = null,
    val batteryTemp: Int? = null, val hz: Int? = null, val state: SupervisorState? = null,
)

private fun androidSample(context: Context, hz: Int?): Sample {
    val mem = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem)
    val total = mem.totalMem.takeIf { it > 0 && mem.availMem in 0..it }
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 0) ?: 0
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    return Sample(
        total?.minus(mem.availMem), total,
        if (scale > 0 && level in 0..scale) (level * 100f / scale).roundToInt() else null,
        intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)?.takeIf { it in -200..800 },
        hz?.takeIf { it in 1..120 },
    )
}

internal fun Modifier.tap(label: String, action: () -> Unit) =
    semantics {
        role = Role.Button
        contentDescription = label
        onClick { action(); true }
    }.pointerInput(action) { detectTapGestures { action() } }

@Composable
internal fun PerformanceDrawer(
    open: Boolean, power: Power, setOpen: (Boolean) -> Unit,
    picked: PowerProfile? = null, problem: String? = null, onNext: () -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var sample by remember { mutableStateOf(Sample()) }
    val toggle by rememberUpdatedState(setOpen)
    LaunchedEffect(open) {
        if (!open) {
            sample = Sample()
            return@LaunchedEffect
        }
        keyboard?.hide()
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            sample = Sample()
            while (true) {
                val hz = view.display?.refreshRate?.takeIf { it.isFinite() }?.roundToInt()
                val device = withContext(Dispatchers.IO) { androidSample(context.applicationContext, hz) }
                sample = device.copy(state = power.sample())
                delay(2000)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (!open) {
            Box(Modifier.align(Alignment.CenterEnd).width(26.dp).fillMaxHeight(.55f)
                .pointerInput(Unit) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (drag < -28.dp.toPx()) toggle(true) },
                    ) { _, dx -> drag += dx }
                }.tap("Mostrar painel lateral") { toggle(true) }, contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.padding(end = 5.dp).size(4.dp, 46.dp).background(Ice.copy(alpha = .66f), CircleShape))
            }
        }
        AnimatedVisibility(open, enter = fadeIn(tween(160)), exit = fadeOut(tween(135))) {
            Box(Modifier.fillMaxSize().background(Color(0x95020811)).tap("Fechar painel") { toggle(false) })
        }
        AnimatedVisibility(open, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(tween(210)) { it }, exit = slideOutHorizontally(tween(165)) { it }) {
            val mode = (picked ?: power.state?.global?.mode)?.takeUnless { power.isSimulated }
            PanelBody(
                sample, power.isSimulated,
                switch = { notice -> if (mode != null) ModeButton(mode, power.globalModes(), picked != null, problem ?: notice, onNext) },
            ) { toggle(false) }
        }
    }
}

/** Everything at one glance: it has to fit without sliding (PanelFitTest). */
@Composable
internal fun PanelBody(sample: Sample, preview: Boolean, switch: @Composable (String?) -> Unit = {}, close: () -> Unit) {
    val state = sample.state
    val onClose by rememberUpdatedState(close)
    Column(Modifier.fillMaxHeight().width(330.dp)
        .background(Color(0xFF0B1B2B))
        .pointerInput(Unit) {
            var drag = 0f
            detectHorizontalDragGestures(
                onDragStart = { drag = 0f }, onDragEnd = { if (drag > 40.dp.toPx()) onClose() },
            ) { _, dx -> drag += dx }
        }
        .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 14.dp)
        .semantics { paneTitle = "Desempenho" },
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.GAUGE, 25.dp, Color.White)
            Text("Desempenho", Modifier.weight(1f).padding(start = 12.dp), fontSize = 22.sp, lineHeight = 27.sp,
                fontWeight = FontWeight.ExtraBold, color = Color.White)
            Hint("B", "Fechar", Modifier.tap("Fechar desempenho", close))
        }
        // Only what is out of the ordinary takes a line of its own.
        val notice = when {
            preview -> "Android · sem serviço Valhalla"
            state == null -> "Aguardando dados do Valhalla"
            !state.verified -> "Perfil não confirmado"
            state.limited -> state.modeLabel
            else -> null
        }
        switch(notice)
        if (preview && notice != null) Text(notice, color = Ice, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Reading("Bateria", sample.battery?.let { "$it%" })
            Reading("Chip", state?.temperatureC?.let { "$it °C" })
            Reading("Ventoinha", VendorFan.byId(state?.fanCurve.orEmpty())?.label ?: state?.fanLevel?.takeIf { it in 0..8 }?.let { "$it / 8" })
        }
        Rule()
        ClockMeter("CPU principal", state?.cpuNowMhz, state?.cpuMhz, Ice)
        ClockMeter("GPU", state?.gpuNowMhz, state?.gpuMhz, Sky)
        val ram = if (sample.used != null && sample.total != null)
            String.format(Locale.forLanguageTag("pt-BR"), "%.1f / %.1f GiB",
                sample.used / 1073741824.0, sample.total / 1073741824.0) else Missing
        Meter("RAM em uso", ram, sample.used?.toFloat()?.div(sample.total ?: 1L), Violet)
        Rule()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Reading("Tela", sample.hz?.let { "$it Hz" })
            Reading("Bateria", sample.batteryTemp?.let { "${(it / 10f).roundToInt()} °C" })
            Spacer(Modifier.weight(1f))
        }
    }
}

/** One button for all the modes: each press goes to the next, in its own colour. */
@Composable
internal fun ModeButton(mode: PowerProfile, modes: List<PowerProfile>, changing: Boolean, problem: String?, onNext: () -> Unit) {
    val color by animateColorAsState(colorOf(mode), tween(160), label = "mode")
    val next by rememberUpdatedState(onNext)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(CORNER))
                .background(color.copy(alpha = .26f)).border(2.dp, color, RoundedCornerShape(CORNER))
                .tap("Trocar o modo. Agora: ${mode.label}") { next() }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Key("A")
            Text(mode.label, Modifier.weight(1f), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                modes.forEach { Box(Modifier.size(8.dp).background(if (it == mode) colorOf(it) else Color(0x40FFFFFF), CircleShape)) }
            }
        }
        Text(
            if (changing) "Trocando…" else problem ?: "Aperte A para trocar o modo do console",
            color = if (problem != null && !changing) ValhallaColors.Warning else ValhallaColors.Muted, fontSize = 12.sp, lineHeight = 16.sp,
        )
    }
}

@Composable
private fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x59FFFFFF)))

@Composable
internal fun RowScope.Reading(name: String, value: String?) {
    Column(Modifier.weight(1f)) {
        Text(name, color = ValhallaColors.Muted, fontSize = 12.sp)
        Text(value ?: Missing, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 18.sp, lineHeight = 25.sp)
    }
}

@Composable
private fun ClockMeter(name: String, now: Int?, limit: Int?, color: Color) {
    val max = limit?.takeIf { it > 0 }
    val value = if (now == null && max == null) Missing else "${now ?: Missing} / ${max ?: Missing} MHz"
    Meter(name, value, if (now != null && max != null) now.toFloat() / max else null, color)
}

@Composable
internal fun Meter(name: String, value: String, fraction: Float?, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold)
            Text(value, fontSize = 14.sp, lineHeight = 19.sp, color = ValhallaColors.OnSurface)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0xFF2A4259))) {
            if (fraction != null) Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(color, CircleShape))
        }
    }
}
