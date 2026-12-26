package org.valhallaos.launcher.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.data.KnownPresets
import org.valhallaos.launcher.data.RomSystems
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
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(item.title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Text(
            RomSystems.byId(item.system)?.label ?: if (item.isGame) "Jogo Android" else "Aplicativo",
            color = ValhallaColors.Muted,
        )
        preset?.let { Text(it.notes, color = ValhallaColors.Muted) }

        FlowRow( // an Android game has more buttons than fit in one line
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PadButton(
                text = if (isOpen) "▶  Voltar ao jogo" else if (item.isGame) "▶  Jogar" else "Abrir",
                onClick = onPlay,
                modifier = Modifier.focusRequester(pageFocus),
                color = ValhallaColors.PlayGreen,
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
        PowerPicker(choice, PowerProfile.entries, onChoice = { choice = it })
        if (choice.mode == PowerProfile.ULTRA) {
            Text(
                "Exige bateria ≥ ${UltraGate.MIN_BATTERY_PERCENT}% e no máximo ${UltraGate.MAX_START_TEMP_C} °C ao " +
                    "abrir o jogo. Se não der, ou se esquentar, o jogo fica em Performance.",
                color = ValhallaColors.Muted,
            )
            if (power.state?.ultraAvailable == false) {
                Text("Este kernel não tem a GPU a 719 MHz: o jogo abre em Performance.", color = ValhallaColors.Warning)
            }
            Row(
                modifier = Modifier.gamepadCard(onConfirm = { confirmed = !confirmed }).padding(12.dp),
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
                    if (choice.mode == PowerProfile.ULTRA && !confirmed) {
                        onMessage("Confirme o overclock para salvar Ultra neste jogo.")
                    } else {
                        onPower(choice)
                    }
                },
            )
            if (saved != null) PadButton("Seguir o modo do console", { onPower(null) })
        }
    }
}

/** Material button with the same focus ring as the cards. */
@Composable
fun PadButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = ValhallaColors.SurfaceVariant,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp).focusRing(interactionSource, CircleShape),
        colors = ButtonDefaults.buttonColors(containerColor = color),
        interactionSource = interactionSource,
    ) { Text(text) }
}
