package org.valhallaos.launcher.ui

import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import org.valhallaos.launcher.model.FanCurves
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.model.VendorFan
import org.valhallaos.launcher.model.vendorDescription
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.ui.theme.ValhallaColors

/** Energy of the whole console: A on a mode puts it into effect at once. */
@Composable
fun PowerScreen(
    power: Power,
    pageFocus: FocusRequester,
    onChoice: (PowerChoice) -> Unit,
    onFanCurve: (String) -> Unit,
    onVendorSettings: () -> Unit,
) {
    val state = power.state
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PAGE_MARGIN, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Energia do console", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = ValhallaColors.OnSurface)
        when {
            power.isSimulated -> {
                // Nothing here would take effect, so nothing here can be chosen.
                val hz = LocalView.current.display?.refreshRate?.roundToInt()
                Text(
                    "Neste sistema quem controla CPU, GPU e ventoinha é o próprio aparelho. " +
                        "Os modos do Valhalla ainda não funcionam aqui.",
                    color = ValhallaColors.OnSurface,
                )
                if (hz != null) Text("Tela agora: $hz Hz", color = ValhallaColors.Muted)
                PadButton("Abrir ajustes do aparelho", onVendorSettings, Modifier.focusRequester(pageFocus), play = true)
                return@Column
            }
            state == null -> Text(power.problem ?: "Consultando o sistema…", color = ValhallaColors.Warning)
            else -> NowRunning(state, power.isVendor)
        }
        PowerPicker(
            choice = state?.global ?: PowerChoice(PowerProfile.BALANCED, PowerProfile.BALANCED.defaultRefreshHz),
            modes = if (power.isVendor) PowerProfile.entries else PowerProfile.entries - PowerProfile.ULTRA,
            vendor = power.isVendor,
            ceilings = power.hasCeilings,
            gpuTopMhz = power.gpuTopMhz,
            onChoice = onChoice,
            pageFocus = pageFocus,
        )
        Text(
            if (power.isVendor) {
                "Vale para tudo que não tem um modo próprio, e muda junto com o menu da AYN. Para um jogo só, aperte X sobre o jogo."
            } else {
                "Vale para tudo que não tem um modo próprio. Para um jogo só, ou para usar Ultra, aperte X sobre o jogo."
            },
            color = ValhallaColors.Muted,
        )
        if (power.isVendor) VendorFanPanel(state?.fanCurve.orEmpty(), onFanCurve) else FanPanel(state?.fanCurve.orEmpty(), onFanCurve)
    }
}

/** AYN's three fan modes; the curve of each one is AYN's. */
@Composable
private fun VendorFanPanel(current: String, onFan: (String) -> Unit) {
    Text("Ventoinha", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        VendorFan.entries.forEach { fan ->
            PadButton(fan.label, { onFan(fan.value.toString()) }, selected = current == fan.value.toString())
        }
    }
}

/** The fan by itself: one bar per temperature, A raises it. */
@Composable
private fun FanPanel(curve: String, onFanCurve: (String) -> Unit) {
    val percents = FanCurves.parse(curve)
    Text("Ventoinha", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
    Text(
        "A curva própria só acrescenta resfriamento: a proteção original continua mandando quando esquenta.",
        color = ValhallaColors.Muted,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PadButton("Automática", { onFanCurve("") }, selected = curve.isEmpty())
        PadButton("Curva própria", { if (percents == null) onFanCurve(FanCurves.save(FanCurves.START)) }, selected = curve.isNotEmpty())
    }
    if (percents == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        percents.forEachIndexed { index, percent ->
            Column(
                Modifier.weight(1f).gamepadCard(onConfirm = { onFanCurve(FanCurves.save(FanCurves.step(percents, index))) }).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("A partir de ${FanCurves.TEMPS[index]} °C", color = ValhallaColors.Muted, fontSize = 12.sp)
                Text("$percent%", color = ValhallaColors.OnSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.fillMaxWidth().height(4.dp).background(ValhallaColors.Panel, CircleShape)) {
                    Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(ValhallaColors.Accent, CircleShape))
                }
            }
        }
    }
}

@Composable
private fun NowRunning(state: SupervisorState, vendor: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val chips = if (vendor) {
            listOf("Tela ${state.active.refreshHz} Hz", "Ventoinha ${VendorFan.byId(state.fanCurve)?.label ?: if (state.fanCurve == "0") "desligada" else "em outro modo"}", "Chip ${state.temperatureC ?: "—"} °C")
        } else {
            listOf(
                "CPU até ${state.cpuMhz} MHz", "GPU até ${state.gpuMhz} MHz",
                "Ventoinha ${state.fanLevel} de 8", "${state.temperatureC} °C",
            )
        }
        chips.forEach {
            Text(
                it, color = ValhallaColors.OnSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(ValhallaColors.Panel, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
    val (text, color) = when {
        !state.verified -> "Não confirmado pelo sistema. ${state.note}" to ValhallaColors.Warning
        state.active.mode != state.global.mode && !state.inGame ->
            "Em ${state.active.mode.label} por enquanto: ${state.note}" to ValhallaColors.Warning
        state.limited -> "O sistema está usando limites menores que os do perfil." to ValhallaColors.Warning
        else -> "✓ Confirmado pelo sistema" + state.note.let { if (it.isEmpty()) "" else ": $it" } to
            ValhallaColors.PlayBright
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
    vendor: Boolean = false,
    ceilings: Boolean = true,
    gpuTopMhz: Int = PowerProfile.ULTRA.gpuMaxMhz,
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
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .gamepadCard(
                        selected = selected,
                        focusRequester = pageFocus.takeIf { selected },
                        onConfirm = {
                            val offered = offered(mode)
                            val hz = listOf(choice.refreshHz, mode.defaultRefreshHz).firstOrNull { it in offered }
                            onChoice(PowerChoice(mode, hz ?: offered.last()))
                        },
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(28.dp, 4.dp).background(colorOf(mode), CircleShape))
                Text(
                    if (selected) "✓ ${mode.label}" else mode.label,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = ValhallaColors.OnSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(if (vendor) mode.vendorDescription else mode.description, color = ValhallaColors.Muted, fontSize = 13.sp, lineHeight = 17.sp)
                Spacer(Modifier.weight(1f).heightIn(min = 6.dp))
                if (ceilings) Meter("CPU", mode.cpuPrimeMaxKhz / 1000, PowerProfile.ULTRA.cpuPrimeMaxKhz / 1000, colorOf(mode))
                if (ceilings) Meter("GPU", minOf(mode.gpuMaxMhz, gpuTopMhz), gpuTopMhz, colorOf(mode))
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

private fun colorOf(mode: PowerProfile) = when (mode) {
    PowerProfile.ECO -> Color(0xFF3DDC7F)
    PowerProfile.BALANCED -> Color(0xFF5AB4FF)
    PowerProfile.PERFORMANCE -> Color(0xFFFFA94D)
    PowerProfile.ULTRA -> Color(0xFFFF5C7A)
}

/** The mode's ceiling against the highest one this project offers. */
@Composable
private fun Meter(name: String, mhz: Int, top: Int, color: Color) {
    Text("$name $mhz MHz", color = ValhallaColors.OnSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    Box(Modifier.fillMaxWidth().height(4.dp).background(ValhallaColors.Panel, CircleShape)) {
        Box(Modifier.fillMaxWidth(mhz.toFloat() / top).fillMaxHeight().background(color, CircleShape))
    }
}

/** Rates this screen really has. */
@Composable
private fun screenRates(): Set<Int> {
    val display: Display? = LocalView.current.display
    return remember(display) { display?.supportedModes.orEmpty().map { it.refreshRate.roundToInt() }.toSet() }
}
