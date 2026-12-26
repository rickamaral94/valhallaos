package org.valhallaos.launcher.ui

import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.ui.theme.ValhallaColors
import kotlin.math.roundToInt

/** Energy of the whole console: A on a mode puts it into effect at once. */
@Composable
fun PowerScreen(power: Power, pageFocus: FocusRequester, onChoice: (PowerChoice) -> Unit) {
    val state = power.state
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Energia do console", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        when {
            power.isSimulated ->
                Text("Prévia: os modos só mudam o aparelho na ROM Valhalla.", color = ValhallaColors.Accent)
            state == null -> Text(power.problem ?: "Consultando o sistema…", color = ValhallaColors.Warning)
            else -> NowRunning(state)
        }
        PowerPicker(
            choice = state?.global ?: PowerChoice(PowerProfile.BALANCED, PowerProfile.BALANCED.defaultRefreshHz),
            modes = PowerProfile.entries - PowerProfile.ULTRA,
            onChoice = onChoice,
            pageFocus = pageFocus,
        )
        Text(
            "Vale para tudo que não tem um modo próprio. Para um jogo só, ou para usar Ultra, aperte X sobre o jogo.",
            color = ValhallaColors.Muted,
        )
    }
}

@Composable
private fun NowRunning(state: SupervisorState) {
    Text(
        "CPU até ${state.cpuMhz} MHz   ·   GPU até ${state.gpuMhz} MHz   ·   " +
            "Ventoinha ${state.fanLevel} de 8   ·   ${state.temperatureC} °C",
        color = ValhallaColors.OnSurface,
    )
    val (text, color) = when {
        !state.verified -> "Não confirmado pelo sistema. ${state.note}" to ValhallaColors.Warning
        state.active.mode != state.global.mode && !state.inGame ->
            "Em ${state.active.mode.label} por enquanto: ${state.note}" to ValhallaColors.Warning
        state.limited -> "O sistema reduziu os clocks para esfriar." to ValhallaColors.Warning
        else -> "✓ Confirmado pelo sistema" + state.note.let { if (it.isEmpty()) "" else ": $it" } to
            ValhallaColors.PlayGreen
    }
    Text(text, color = color)
}

/** One card per mode and a button that steps through the screen rates. */
@Composable
fun PowerPicker(
    choice: PowerChoice,
    modes: List<PowerProfile>,
    onChoice: (PowerChoice) -> Unit,
    pageFocus: FocusRequester? = null,
) {
    val rates = screenRates()
    fun offered(mode: PowerProfile) =
        mode.refreshHzOptions.filter { it in rates }.ifEmpty { mode.refreshHzOptions.toList() }
    Row(
        modifier = Modifier.height(IntrinsicSize.Min), // all cards equally tall
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        modes.forEach { mode ->
            val selected = mode == choice.mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        if (selected) ValhallaColors.SurfaceVariant else ValhallaColors.Surface,
                        RoundedCornerShape(12.dp),
                    )
                    .then(if (selected && pageFocus != null) Modifier.focusRequester(pageFocus) else Modifier)
                    .gamepadCard(onConfirm = {
                        val offered = offered(mode)
                        val hz = listOf(choice.refreshHz, mode.defaultRefreshHz).firstOrNull { it in offered }
                        onChoice(PowerChoice(mode, hz ?: offered.last()))
                    })
                    .padding(12.dp),
            ) {
                Column {
                    Text(
                        if (selected) "✓ ${mode.label}" else mode.label,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = ValhallaColors.OnSurface,
                    )
                    Text(mode.description, color = ValhallaColors.Muted, fontSize = 12.sp)
                    Text(
                        "CPU ${mode.cpuPrimeMaxKhz / 1000} MHz\nGPU ${mode.gpuMaxMhz} MHz",
                        color = ValhallaColors.Muted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
    val offered = offered(choice.mode)
    PadButton(
        text = "Tela: ${choice.refreshHz} Hz" + if (offered.size > 1) "  (A troca)" else "",
        onClick = {
            val next = offered[(offered.indexOf(choice.refreshHz) + 1) % offered.size]
            if (next != choice.refreshHz) onChoice(choice.copy(refreshHz = next))
        },
    )
}

/** Rates this screen really has. */
@Composable
private fun screenRates(): Set<Int> {
    val display: Display? = LocalView.current.display
    return remember(display) { display?.supportedModes.orEmpty().map { it.refreshRate.roundToInt() }.toSet() }
}
