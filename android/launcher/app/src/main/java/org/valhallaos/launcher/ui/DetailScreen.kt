package org.valhallaos.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.data.KnownPresets
import org.valhallaos.launcher.data.Streams
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.supervisor.Power

/** What can be changed about a game, one page for each. */
enum class DetailGroup(val label: String) { SPEED("Desempenho"), CONTROLS("Controles"), MORE("Mais opções") }

/**
 * One game: its art, Jogar, and what is in force. All of it fits the screen;
 * the changes themselves are one press further, in the page of each [DetailGroup].
 */
@Composable
fun DetailScreen(
    item: LibraryItem,
    group: DetailGroup?,
    cameFrom: DetailGroup?,
    onGroup: (DetailGroup) -> Unit,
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
    val playable = item.isGame || Streams.isStream(item)
    val mode = saved?.mode?.label ?: automatic?.let { "Automático (${it.mode.label})" }
        ?: ("Segue o console" + power.state?.let { " (${it.global.mode.label})" }.orEmpty())
    if (group == null) {
        Front(item, cameFrom, onGroup, favorite, pageFocus, emulator, isOpen, onPlay, onRestart, onFavorite, batteryUse, playable, mode, tuning)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PAGE_MARGIN).padding(bottom = 14.dp)) {
        PageTitle(group.label, item.title)
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when (group) {
                DetailGroup.SPEED -> {
                    OptionRow(
                        "Modo de energia", onPower, mode,
                        detail = "Prévia: só muda o aparelho na ROM Valhalla.".takeIf { power.isSimulated },
                        glyph = Glyph.BOLT, focus = pageFocus, opens = true,
                    )
                    if (saved != null) OptionRow("Taxa da tela", onRefresh, "${saved.refreshHz} Hz", glyph = Glyph.TV, opens = true)
                    if (playable) SpeedTools(tuning, readyCpu, power.hasCeilings, onTuning)
                    KnownPresets.byPackage[item.packageName]?.let { Note(it.notes, Modifier.padding(top = 10.dp), color = Color(0xFFD5E4EF)) }
                }
                DetailGroup.CONTROLS -> ControlTools(tuning, power.isSimulated || power.isVendor, pageFocus, onTuning, onEditTouches)
                DetailGroup.MORE -> {
                    OptionRow("Trocar capa", onCover, glyph = Glyph.IMAGE, focus = pageFocus, opens = true)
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
                    if (item.packageName != null && item.shortcut == null) {
                        OptionRow(if (item.isGame) "Mover para Aplicativos" else "Mover para Jogos", { onIsGame(!item.isGame) }, glyph = Glyph.APPS)
                        OptionRow("Desinstalar", onAppInfo, glyph = Glyph.SLIDERS, opens = true)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Front(
    item: LibraryItem, cameFrom: DetailGroup?, onGroup: (DetailGroup) -> Unit, favorite: Boolean, pageFocus: FocusRequester,
    emulator: String?, isOpen: Boolean, onPlay: () -> Unit, onRestart: () -> Unit, onFavorite: () -> Unit,
    batteryUse: String?, playable: Boolean, mode: String, tuning: GameTuning,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val height = maxHeight
    val play = remember { FocusRequester() }
    Row(
        // Only a very long name needs to scroll.
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(horizontal = PAGE_MARGIN, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                item.title, fontSize = 36.sp, lineHeight = 39.sp, fontWeight = FontWeight.ExtraBold,
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    if (item.isGame) groupOf(item) else "Aplicativo",
                    emulator ?: "Falta instalar o emulador".takeIf { item.system != null },
                ).joinToString("  ·  "),
                Modifier.padding(top = 5.dp), color = Color(0xFFE2EDF5), fontSize = 15.sp,
            )
            if (batteryUse != null) Text("Bateria: $batteryUse", Modifier.padding(top = 3.dp), color = Color(0xFFE2EDF5), fontSize = 15.sp)
            FlowRow(
                Modifier.padding(top = 18.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PadButton(
                    text = when {
                        isOpen -> if (playable) "▶  Voltar ao jogo" else "Voltar ao aplicativo"
                        item.isGame -> "▶  Jogar"
                        else -> "Abrir"
                    },
                    onClick = onPlay,
                    modifier = Modifier.widthIn(min = 230.dp).heightIn(min = 52.dp).focusRequester(play).then(if (cameFrom == null) Modifier.focusRequester(pageFocus) else Modifier),
                    play = true,
                )
                // Apps decide by themselves what a new start means; ROMs restart.
                if (isOpen && (item.packageName == null || item.shortcut != null)) PadButton("Começar de novo", onRestart, Modifier.heightIn(min = 52.dp))
                if (item.isGame) PadButton(if (favorite) "★ Favorito" else "☆ Favoritar", onFavorite, Modifier.heightIn(min = 52.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                DetailGroup.entries.filter { it != DetailGroup.CONTROLS || playable }.forEach { group ->
                    // Up from a line this wide would land on Favoritar.
                    Box(if (group == DetailGroup.SPEED) Modifier.focusProperties { up = play } else Modifier) { OptionRow(
                        group.label, { onGroup(group) },
                        when (group) {
                            DetailGroup.SPEED -> mode
                            DetailGroup.CONTROLS -> controlsOf(tuning)
                            DetailGroup.MORE -> if (item.system != null) "Capa, emulador e biblioteca" else "Capa e biblioteca"
                        },
                        glyph = when (group) {
                            DetailGroup.SPEED -> Glyph.BOLT
                            DetailGroup.CONTROLS -> Glyph.PAD
                            DetailGroup.MORE -> Glyph.SLIDERS
                        },
                        focus = pageFocus.takeIf { cameFrom == group }, opens = true,
                    ) }
                }
            }
        }
        if (item.panorama == null) {
            Cover(
                item, rememberArtwork(item),
                Modifier.padding(start = 34.dp, end = 10.dp).height(if (item.isGame) 312.dp else 200.dp)
                    .aspectRatio(if (item.isGame) .72f else 1f).clip(RoundedCornerShape(CORNER)),
                showTitle = false,
            )
        }
    }
}

internal fun controlsOf(tuning: GameTuning): String = listOfNotNull(
    tuning.turbo.takeIf { it.isNotEmpty() }?.let { on -> "Turbo em " + GameTuning.TURBO_BUTTONS.filter { it in on }.joinToString(", ") { it.uppercase() } },
    when (tuning.touches) {
        0 -> null
        1 -> "1 toque"
        else -> "${tuning.touches} toques"
    },
).joinToString("  ·  ").ifEmpty { "Padrão" }

@Composable
private fun SpeedTools(tuning: GameTuning, readyCpu: CpuPlan, canTuneCpu: Boolean, onTuning: (GameTuning) -> Unit) {
    if (canTuneCpu) OptionRow(
        // After the last one, back to automatic.
        "Processador", { onTuning(tuning.copy(cpu = CpuPlan.entries.getOrNull((tuning.cpu?.ordinal ?: -1) + 1))) },
        tuning.cpu?.label ?: "Automático (${readyCpu.label})",
        detail = "${(tuning.cpu ?: readyCpu).detail} Só no Ultra, na próxima abertura.",
        glyph = Glyph.SLIDERS,
    )
    OptionRow("Números na tela", {
        onTuning(tuning.copy(hud = HudMode.entries[(tuning.hud.ordinal + 1) % HudMode.entries.size]))
    }, tuning.hud.label.replaceFirstChar { it.uppercase() }, detail = "Quadros por segundo e temperatura por cima do jogo.", glyph = Glyph.GAUGE)
}

/** What the controller does in the game. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ControlTools(tuning: GameTuning, limited: Boolean, focus: FocusRequester, onTuning: (GameTuning) -> Unit, onEditTouches: () -> Unit) {
    if (limited) Note("No firmware da AYN, turbo e toques mapeados ainda não funcionam.", Modifier.padding(bottom = 6.dp))
    // From a line as wide as the screen, down would land in the middle of the buttons.
    val first = remember { FocusRequester() }
    val toFirst = Modifier.focusProperties { down = first }
    Box(if (tuning.touches == 0) toFirst else Modifier) {
        OptionRow(
            "Mapear toques", onEditTouches, if (tuning.touches == 0) "" else "${tuning.touches} posicionados",
            detail = "Abre o jogo para escolher onde cada botão toca na tela.", glyph = Glyph.PAD, focus = focus, opens = true,
        )
    }
    if (tuning.touches > 0) Box(toFirst) { OptionRow("Apagar toques", { onTuning(tuning.copy(touch = emptyMap(), move = null, look = null)) }, glyph = Glyph.PAD) }
    Text("Turbo", Modifier.padding(top = 16.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Note("Segurar o botão repete o aperto sozinho.", Modifier.padding(bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GameTuning.TURBO_BUTTONS.forEach { button ->
            val on = button in tuning.turbo
            PadButton(
                (if (on) "✓ " else "") + button.uppercase(),
                { onTuning(tuning.copy(turbo = if (on) tuning.turbo - button else tuning.turbo + button)) },
                if (button == GameTuning.TURBO_BUTTONS.first()) Modifier.focusRequester(first) else Modifier,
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
