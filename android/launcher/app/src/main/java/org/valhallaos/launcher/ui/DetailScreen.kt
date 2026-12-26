package org.valhallaos.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.supervisor.UltraGate
import org.valhallaos.launcher.ui.theme.ValhallaColors

@Composable
fun DetailScreen(
    item: LibraryItem,
    favorite: Boolean,
    pageFocus: FocusRequester,
    state: SupervisorState?,
    simulated: Boolean,
    onPlay: () -> Unit,
    onFavorite: () -> Unit,
    onCover: () -> Unit,
    onIsGame: (Boolean) -> Unit,
    onApplyMode: (PowerProfile, refreshHz: Int, ultraOptIn: Boolean) -> Unit,
) {
    val preset = KnownPresets.byPackage[item.packageName]
    var selectedMode by remember(item.id) { mutableStateOf(preset?.profile ?: PowerProfile.BALANCED) }
    var optIn by remember(item.id) { mutableStateOf(false) }
    val refreshHz = selectedMode.refreshOrDefault(preset?.refreshHz ?: selectedMode.defaultRefreshHz)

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

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadButton(
                text = if (item.isGame) "▶  Jogar" else "Abrir",
                onClick = onPlay,
                modifier = Modifier.focusRequester(pageFocus),
                color = ValhallaColors.PlayGreen,
            )
            if (item.isGame) PadButton(if (favorite) "★ Favorito" else "☆ Favoritar", onFavorite)
            PadButton("Trocar capa", onCover)
            if (item.packageName != null) {
                PadButton(if (item.isGame) "Mover para Aplicativos" else "Mover para Jogos", { onIsGame(!item.isGame) })
            }
        }

        Text(
            "Modo de energia",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = ValhallaColors.OnSurface,
        )
        state?.let {
            Text(
                if (simulated) {
                    "Prévia: os modos só mudam o aparelho na ROM Valhalla."
                } else {
                    "Ativo agora: ${it.activeProfile.label} · ${it.refreshHz} Hz"
                },
                color = ValhallaColors.Accent,
            )
        }
        Row(
            modifier = Modifier.height(IntrinsicSize.Min), // all four cards equally tall
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PowerProfile.entries.forEach { mode ->
                val selected = mode == selectedMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(
                            if (selected) ValhallaColors.SurfaceVariant else ValhallaColors.Surface,
                            RoundedCornerShape(12.dp),
                        )
                        .gamepadCard(onConfirm = { selectedMode = mode })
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
        if (selectedMode == PowerProfile.ULTRA) {
            Text(
                "Exige bateria ≥ ${UltraGate.MIN_BATTERY_PERCENT}% e no máximo " +
                    "${UltraGate.MAX_START_TEMP_C.toInt()} °C para iniciar. Se esquentar, volta para Performance.",
                color = ValhallaColors.Muted,
            )
            Row(
                modifier = Modifier.gamepadCard(onConfirm = { optIn = !optIn }).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(checked = optIn, onCheckedChange = null)
                Text(
                    "Confirmo a GPU em overclock para este jogo nesta sessão",
                    color = ValhallaColors.OnSurface,
                )
            }
        }
        PadButton(
            text = "Aplicar ${selectedMode.label} · $refreshHz Hz",
            onClick = { onApplyMode(selectedMode, refreshHz, optIn) },
        )
        Text(
            "Ao sair do jogo, o supervisor restaura o perfil global (Balanceado).",
            color = ValhallaColors.Muted,
            fontSize = 13.sp,
        )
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
