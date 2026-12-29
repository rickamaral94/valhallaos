package org.valhallaos.launcher.ui

import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import org.valhallaos.launcher.ui.theme.LocalAccent
import org.valhallaos.launcher.ui.theme.ValhallaColors

/** Energy of the whole console: A on a mode puts it into effect at once. */
@Composable
fun PowerScreen(
    power: Power,
    pageFocus: FocusRequester,
    onChoice: (PowerChoice) -> Unit,
    onFanCurve: (String) -> Unit,
    onVendorSettings: () -> Unit,
    ask: (Question) -> Unit,
) {
    val state = power.state
    val rates = screenRates()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PAGE_MARGIN).padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        PageTitle("Energia do console", state?.let { nowRunning(it, power.isVendor) }.orEmpty())
        if (power.isSimulated) {
            // Nothing here would take effect, so nothing here can be chosen.
            val hz = LocalView.current.display?.refreshRate?.roundToInt()
            Text(
                "Neste sistema quem controla CPU, GPU e ventoinha é o próprio aparelho. " +
                    "Os modos do Valhalla ainda não funcionam aqui.",
                color = ValhallaColors.OnSurface,
            )
            if (hz != null) Note("Tela agora: $hz Hz")
            PadButton("Abrir ajustes do aparelho", onVendorSettings, Modifier.focusRequester(pageFocus), play = true)
            return@Column
        }
        if (state == null) Text(power.problem ?: "Consultando o sistema…", color = ValhallaColors.Warning) else Confirmation(state)
        val choice = state?.global ?: PowerChoice(PowerProfile.BALANCED, PowerProfile.BALANCED.defaultRefreshHz)
        val modes = power.globalModes()
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            modes.forEach { mode ->
                OptionRow(
                    mode.label, { onChoice(choice.to(mode, rates)) },
                    value = listOfNotNull(power.ceiling(mode), "✓ Ativo".takeIf { mode == choice.mode }).joinToString("   ·   "),
                    detail = power.describe(mode), chip = colorOf(mode), focus = pageFocus.takeIf { mode == choice.mode },
                )
            }
            if (!power.isVendor) {
                val ultra = PowerProfile.ULTRA
                val ready = state?.ultraAvailable != false
                OptionRow(
                    ultra.label,
                    {
                        ask(
                            Question(
                                ultra.label,
                                if (ready) "Vale por jogo: na biblioteca, aperte X sobre o jogo e escolha Ultra."
                                else "A GPU deste sistema está na tabela original. Sem a de 692 MHz, um jogo em Ultra abre em Performance.",
                                listOf(Choice("Entendi") {}),
                            ),
                        )
                    },
                    value = if (ready) listOfNotNull(power.ceiling(ultra), "Só por jogo").joinToString("   ·   ") else "Não instalado",
                    detail = power.describe(ultra), chip = colorOf(ultra),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            OptionRow("Taxa da tela", { ask(askRefresh(choice, rates, onChoice)) }, "${choice.refreshHz} Hz", glyph = Glyph.TV, opens = true)
            if (power.isVendor) {
                val fan = state?.fanCurve.orEmpty()
                OptionRow("Ventoinha", {
                    ask(
                        Question(
                            "Ventoinha", "A curva de cada opção é a da própria AYN.",
                            VendorFan.entries.map { Choice(it.label, if (it.value.toString() == fan) "✓ Ativa" else "") { onFanCurve(it.value.toString()) } },
                            VendorFan.entries.indexOfFirst { it.value.toString() == fan }.coerceAtLeast(0),
                        ),
                    )
                }, VendorFan.byId(fan)?.label ?: if (fan == "0") "Desligada" else "Outro modo", glyph = Glyph.FAN, opens = true)
            }
        }
        Note(
            if (power.isVendor) {
                "Cada modo é um teto: o chip só chega lá quando o jogo pede. Vale para tudo que não tem um modo próprio, " +
                    "e muda junto com o menu da AYN. Para um jogo só, aperte X sobre o jogo."
            } else {
                "Vale para tudo que não tem um modo próprio. Para um jogo só, ou para usar Ultra, aperte X sobre o jogo."
            },
        )
        if (!power.isVendor) FanPanel(state?.fanCurve.orEmpty(), onFanCurve)
    }
}

/** What the whole console may run in; on Valhalla OS, Ultra belongs to a game. */
internal fun Power.globalModes() = if (isVendor) PowerProfile.entries else PowerProfile.entries - PowerProfile.ULTRA

/** The next one, and after the last the first again. */
internal fun List<PowerProfile>.after(mode: PowerProfile) = this[(indexOf(mode) + 1) % size]

internal fun Power.describe(mode: PowerProfile) = if (isVendor) mode.vendorDescription else mode.description

/** "GPU até 550 MHz", or null while no ceiling of ours is in effect. */
internal fun Power.ceiling(mode: PowerProfile): String? =
    if (hasCeilings) "GPU até ${minOf(mode.gpuMaxMhz, gpuTopMhz)} MHz" else null

private fun PowerProfile.offered(rates: Set<Int>) = refreshHzOptions.filter { it in rates }.ifEmpty { refreshHzOptions.toList() }

/** The same screen rate in another mode, when that mode and the screen have it. */
internal fun PowerChoice.to(mode: PowerProfile, rates: Set<Int>): PowerChoice {
    val offered = mode.offered(rates)
    return PowerChoice(mode, listOf(refreshHz, mode.defaultRefreshHz).firstOrNull { it in offered } ?: offered.last())
}

internal fun askRefresh(choice: PowerChoice, rates: Set<Int>, onChoice: (PowerChoice) -> Unit): Question {
    val offered = choice.mode.offered(rates)
    return Question(
        "Taxa da tela em ${choice.mode.label}",
        "Mais Hz deixam o movimento mais liso e gastam mais bateria.".takeIf { offered.size > 1 } ?: "Este modo só usa ${offered.first()} Hz.",
        offered.map { Choice("$it Hz", if (it == choice.refreshHz) "✓ Ativa" else "") { if (it != choice.refreshHz) onChoice(choice.copy(refreshHz = it)) } },
        offered.indexOf(choice.refreshHz).coerceAtLeast(0),
    )
}

/** The fan by itself: one bar per temperature, A raises it. */
@Composable
private fun FanPanel(curve: String, onFanCurve: (String) -> Unit) {
    val percents = FanCurves.parse(curve)
    Text("Ventoinha", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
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
                Modifier.weight(1f).gamepadCard({ onFanCurve(FanCurves.save(FanCurves.step(percents, index))) }).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("A partir de ${FanCurves.TEMPS[index]} °C", color = ValhallaColors.Muted, fontSize = 12.sp)
                Text("$percent%", color = ValhallaColors.OnSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.fillMaxWidth().height(4.dp).background(ValhallaColors.Panel, CircleShape)) {
                    Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(LocalAccent.current, CircleShape))
                }
            }
        }
    }
}

private fun nowRunning(state: SupervisorState, vendor: Boolean) = listOfNotNull(
    state.temperatureC?.let { "Chip $it °C" },
    "Tela ${state.active.refreshHz} Hz",
    state.fanLevel?.takeUnless { vendor }?.let { "Ventoinha $it de 8" },
).joinToString("   ·   ")

@Composable
private fun Confirmation(state: SupervisorState) {
    val (text, color) = when {
        !state.verified -> "Não confirmado pelo sistema. ${state.note}" to ValhallaColors.Warning
        state.active.mode != state.global.mode && !state.inGame ->
            "Em ${state.active.mode.label} por enquanto: ${state.note}" to ValhallaColors.Warning
        state.cooling.isNotEmpty() -> "Esfriando: ${state.cooling} mais lento por enquanto. Volta sozinho." to ValhallaColors.Warning
        state.limited -> "O sistema está usando limites menores que os do perfil." to ValhallaColors.Warning
        else -> "✓ Confirmado pelo sistema" + state.note.let { if (it.isEmpty()) "" else ": $it" } to ValhallaColors.PlayBright
    }
    Text(text, color = color, fontSize = 14.sp)
}

internal fun colorOf(mode: PowerProfile) = when (mode) {
    PowerProfile.ECO -> Color(0xFF3DE0A0)
    PowerProfile.BALANCED -> Color(0xFF4DB1FF)
    PowerProfile.PERFORMANCE -> Color(0xFFFF4D4D)
    PowerProfile.ULTRA -> Color(0xFFA86BFF)
}

/** Rates this screen really has. */
@Composable
internal fun screenRates(): Set<Int> {
    val display: Display? = LocalView.current.display
    return remember(display) { display?.supportedModes.orEmpty().map { it.refreshRate.roundToInt() }.toSet() }
}
