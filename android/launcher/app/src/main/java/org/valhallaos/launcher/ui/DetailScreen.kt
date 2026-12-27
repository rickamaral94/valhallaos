package org.valhallaos.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.data.KnownPresets
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.UltraGate
import org.valhallaos.launcher.ui.theme.ValhallaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    item: LibraryItem,
    favorite: Boolean,
    pageFocus: FocusRequester,
    saved: PowerChoice?,
    power: Power,
    isOpen: Boolean,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onAppInfo: () -> Unit,
    onFavorite: () -> Unit,
    onCover: () -> Unit,
    onIsGame: (Boolean) -> Unit,
    onPower: (PowerChoice?) -> Unit,
    onMessage: (String) -> Unit,
    tuning: GameTuning,
    onTuning: (GameTuning) -> Unit,
    onEditTouches: () -> Unit,
) {
    val preset = KnownPresets.byPackage[item.packageName]
    var choice by remember(item.id) {
        mutableStateOf(
            saved
                ?: preset?.let { PowerChoice(it.profile, it.profile.refreshOrDefault(it.refreshHz)) }
                ?: power.state?.global
                ?: PowerChoice(PowerProfile.BALANCED, PowerProfile.BALANCED.defaultRefreshHz),
        )
    }
    var confirmed by remember(item.id) { mutableStateOf(saved?.mode == PowerProfile.ULTRA) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PAGE_MARGIN, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.Bottom) {
            Cover(
                item, rememberArtwork(item),
                Modifier.width(84.dp).aspectRatio(if (item.isGame) 0.75f else 1f).clip(RoundedCornerShape(12.dp)),
                showTitle = false,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    item.title, fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold,
                    color = ValhallaColors.OnSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    RomSystems.byId(item.system)?.label ?: if (item.isGame) "Jogo Android" else "Aplicativo",
                    color = ValhallaColors.Muted,
                )
                preset?.let { Text(it.notes, color = ValhallaColors.Muted, fontSize = 13.sp) }
            }
        }

        FlowRow( // an Android game has more buttons than fit in one line
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PadButton(
                text = if (isOpen) "▶  Voltar ao jogo" else if (item.isGame) "▶  Jogar" else "Abrir",
                onClick = onPlay,
                modifier = Modifier.focusRequester(pageFocus),
                play = true,
            )
            // Apps decide by themselves what a new start means; ROMs restart.
            if (isOpen && item.packageName == null) PadButton("Começar de novo", onRestart)
            if (item.isGame) PadButton(if (favorite) "★ Favorito" else "☆ Favoritar", onFavorite)
            PadButton("Trocar capa", onCover)
            if (item.packageName != null) {
                PadButton(if (item.isGame) "Mover para Apps" else "Mover para Jogos", { onIsGame(!item.isGame) })
                PadButton("Desinstalar…", onAppInfo)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (item.isGame) "Modo de energia deste jogo" else "Modo de energia deste app",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = ValhallaColors.OnSurface,
            )
            Text(
                when {
                    power.isSimulated -> "Prévia: os modos só mudam o aparelho na ROM Valhalla."
                    saved != null -> "Salvo: ${saved.label}. Vale sempre que este jogo abrir; ao sair, volta o modo do console."
                    else -> "Seguindo o modo do console" + power.state?.let { " (${it.global.label})" }.orEmpty() + "."
                },
                color = ValhallaColors.Accent,
            )
        }
        PowerPicker(choice, PowerProfile.entries, onChoice = { choice = it }, vendor = power.isVendor, ceilings = power.hasCeilings, gpuTopMhz = power.gpuTopMhz)
        if (choice.mode == PowerProfile.ULTRA && !power.isVendor) {
            Text(
                "Exige bateria ≥ ${UltraGate.MIN_BATTERY_PERCENT}% e no máximo ${UltraGate.MAX_START_TEMP_C} °C ao " +
                    "abrir o jogo. Se não der, ou se esquentar, o jogo fica em Performance.",
                color = ValhallaColors.Muted,
            )
            if (power.state?.ultraAvailable == false) {
                Text("Este kernel não tem a GPU a 719 MHz: o jogo abre em Performance.", color = ValhallaColors.Warning)
            }
            Row(
                modifier = Modifier.gamepadCard(onConfirm = { confirmed = !confirmed }).padding(end = 16.dp, top = 4.dp, bottom = 4.dp, start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(checked = confirmed, onCheckedChange = null)
                Text("Confirmo a GPU em overclock para este jogo", color = ValhallaColors.OnSurface)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadButton(
                text = "Salvar ${choice.label}",
                onClick = {
                    if (choice.mode == PowerProfile.ULTRA && !confirmed && !power.isVendor) {
                        onMessage("Confirme o overclock para salvar Ultra neste jogo.")
                    } else {
                        onPower(choice)
                    }
                },
            )
            if (saved != null) PadButton("Seguir o modo do console", { onPower(null) })
        }
        if (item.isGame) GameToolsPanel(tuning, power.isSimulated || power.isVendor, onTuning, onEditTouches)
    }
}

/** What stays on top of the game, and what the controller does in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameToolsPanel(
    tuning: GameTuning,
    simulated: Boolean,
    onTuning: (GameTuning) -> Unit,
    onEditTouches: () -> Unit,
) {
    Text("Ferramentas deste jogo", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
    if (simulated) {
        Text(
            "No firmware da AYN o painel funciona; turbo e toques mapeados ainda não.",
            color = ValhallaColors.Accent,
        )
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PadButton("Painel na tela: ${tuning.hud.label}", {
            onTuning(tuning.copy(hud = HudMode.entries[(tuning.hud.ordinal + 1) % HudMode.entries.size]))
        })
        PadButton(if (tuning.touches == 0) "Mapear toques…" else "Mapear toques… (${tuning.touches})", onEditTouches)
        if (tuning.touches > 0) {
            PadButton("Apagar toques", { onTuning(tuning.copy(touch = emptyMap(), move = null, look = null)) })
        }
    }
    Text("Turbo: segurar o botão repete o aperto sozinho.", color = ValhallaColors.Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GameTuning.TURBO_BUTTONS.forEach { button ->
            val on = button in tuning.turbo
            PadButton(
                (if (on) "✓ " else "") + button.uppercase(),
                { onTuning(tuning.copy(turbo = if (on) tuning.turbo - button else tuning.turbo + button)) },
                selected = on, compact = true,
            )
        }
        val rates = GameTuning.TURBO_RATES
        PadButton(
            "${tuning.turboHz} por segundo",
            { onTuning(tuning.copy(turboHz = rates[(rates.indexOf(tuning.turboHz) + 1) % rates.size])) },
            compact = true,
        )
    }
    if (tuning.usesInput) {
        Text("Se algo prender no jogo, segure SELECT e START por 2 segundos: o controle volta ao normal.", color = ValhallaColors.Muted)
    }
}
