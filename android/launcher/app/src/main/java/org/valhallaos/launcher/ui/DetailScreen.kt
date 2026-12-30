package org.valhallaos.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.data.Streams
import org.valhallaos.launcher.data.KnownPresets
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.supervisor.Power

/** One game: its art, Jogar, and one line per thing that can be changed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    item: LibraryItem,
    favorite: Boolean,
    pageFocus: FocusRequester,
    saved: PowerChoice?,
    automatic: PowerChoice?,
    power: Power,
    emulator: String?,
    isOpen: Boolean,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onAppInfo: () -> Unit,
    onFavorite: () -> Unit,
    onCover: () -> Unit,
    onIsGame: (Boolean) -> Unit,
    stored: Boolean,
    onStored: (Boolean) -> Unit,
    onPower: () -> Unit,
    onRefresh: () -> Unit,
    onEmulator: () -> Unit,
    tuning: GameTuning,
    readyCpu: CpuPlan,
    batteryUse: String?,
    onTuning: (GameTuning) -> Unit,
    onEditTouches: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PAGE_MARGIN).padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 208.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    item.title, fontSize = 36.sp, lineHeight = 39.sp, fontWeight = FontWeight.ExtraBold,
                    color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 520.dp),
                )
                Text(
                    listOfNotNull(if (item.isGame) groupOf(item) else "Aplicativo", emulator).joinToString("  ·  "),
                    color = Color(0xFFE2EDF5), fontSize = 15.sp,
                )
                if (batteryUse != null) Text("Bateria: $batteryUse", color = Color(0xFFE2EDF5), fontSize = 15.sp)
                KnownPresets.byPackage[item.packageName]?.let { Note(it.notes, color = Color(0xFFD5E4EF)) }
                FlowRow(
                    Modifier.padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PadButton(
                        text = if (isOpen) "▶  Voltar ao jogo" else if (item.isGame) "▶  Jogar" else "Abrir",
                        onClick = onPlay,
                        modifier = Modifier.widthIn(min = 178.dp).focusRequester(pageFocus),
                        play = true,
                    )
                    // Apps decide by themselves what a new start means; ROMs restart.
                    if (isOpen && (item.packageName == null || item.shortcut != null)) PadButton("Começar de novo", onRestart)
                    if (item.isGame) PadButton(if (favorite) "★ Favorito" else "☆ Favoritar", onFavorite)
                }
            }
            if (item.panorama == null) {
                Box(Modifier.padding(start = 20.dp, end = 10.dp)) {
                    Cover(
                        item, rememberArtwork(item),
                        Modifier.height(190.dp).aspectRatio(if (item.isGame) .75f else 1f).clip(RoundedCornerShape(CORNER)),
                        showTitle = false,
                    )
                }
            }
        }
        Text(
            if (item.isGame) "Opções do jogo" else "Opções do aplicativo",
            Modifier.padding(top = 8.dp, bottom = 7.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            OptionRow(
                "Modo de energia", onPower,
                saved?.mode?.label ?: automatic?.let { "Automático (${it.mode.label})" } ?: ("Segue o console" + power.state?.let { " (${it.global.mode.label})" }.orEmpty()),
                detail = "Prévia: só muda o aparelho na ROM Valhalla.".takeIf { power.isSimulated },
                glyph = Glyph.BOLT, opens = true,
            )
            if (saved != null) OptionRow("Taxa da tela", onRefresh, "${saved.refreshHz} Hz", glyph = Glyph.TV, opens = true)
            if (item.system != null) OptionRow("Emulador", onEmulator, emulator ?: "Falta instalar", glyph = Glyph.PAD, opens = true)
            if (item.shortcut != null) {
                OptionRow(
                    if (stored) "Voltar para a biblioteca" else "Tirar da biblioteca", { onStored(!stored) },
                    detail = "O jogo continua instalado no aplicativo dele.", glyph = Glyph.FOLDER,
                )
            }
            if (item.uri != null) {
                OptionRow(
                    if (stored) "Voltar para a biblioteca" else "Guardar só o arquivo", { onStored(!stored) },
                    detail = if (stored) "Está guardado: o arquivo continua no lugar, sem aparecer entre os jogos."
                    else "Para quem joga a versão nativa: sai da biblioteca e o arquivo continua no lugar.",
                    glyph = Glyph.FOLDER,
                )
            }
            OptionRow("Trocar capa", onCover, glyph = Glyph.IMAGE, opens = true)
            if (item.packageName != null && item.shortcut == null) {
                OptionRow(if (item.isGame) "Mover para Aplicativos" else "Mover para Jogos", { onIsGame(!item.isGame) }, glyph = Glyph.APPS)
                OptionRow("Desinstalar", onAppInfo, glyph = Glyph.SLIDERS, opens = true)
            }
        }
        if (item.isGame || Streams.isStream(item)) GameTools(tuning, readyCpu, power.hasCeilings, power.isSimulated || power.isVendor, onTuning, onEditTouches)
    }
}

/** What stays on top of the game, and what the controller does in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameTools(tuning: GameTuning, readyCpu: CpuPlan, canTuneCpu: Boolean, limited: Boolean, onTuning: (GameTuning) -> Unit, onEditTouches: () -> Unit) {
    Text("Durante o jogo", Modifier.padding(top = 16.dp, bottom = 4.dp), fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White)
    if (limited) Note("No firmware da AYN os números na tela funcionam; turbo e toques mapeados ainda não.", Modifier.padding(bottom = 6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OptionRow("Números na tela", {
            onTuning(tuning.copy(hud = HudMode.entries[(tuning.hud.ordinal + 1) % HudMode.entries.size]))
        }, tuning.hud.label.replaceFirstChar { it.uppercase() }, glyph = Glyph.GAUGE)
        if (canTuneCpu) OptionRow(
            // After the last one, back to automatic.
            "Processador", { onTuning(tuning.copy(cpu = CpuPlan.entries.getOrNull((tuning.cpu?.ordinal ?: -1) + 1))) },
            tuning.cpu?.label ?: "Automático (${readyCpu.label})",
            detail = "${(tuning.cpu ?: readyCpu).detail} Só no Ultra, na próxima abertura.",
            glyph = Glyph.BOLT,
        )
        OptionRow("Mapear toques", onEditTouches, if (tuning.touches == 0) "" else "${tuning.touches} posicionados", glyph = Glyph.PAD, opens = true)
        if (tuning.touches > 0) OptionRow("Apagar toques", { onTuning(tuning.copy(touch = emptyMap(), move = null, look = null)) }, glyph = Glyph.PAD)
    }
    Note("Turbo: segurar o botão repete o aperto sozinho.", Modifier.padding(top = 12.dp, bottom = 6.dp))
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
        Note("Se algo prender no jogo, segure SELECT e START por 2 segundos: o controle volta ao normal.", Modifier.padding(top = 8.dp))
    }
}
