package org.valhallaos.launcher.ui

import android.provider.Settings
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.ui.theme.ValhallaColors

/** What a library page can do with an item. [card] says where focus returns. */
class ItemActions(
    val onPlay: (LibraryItem, card: String) -> Unit,
    val onOptions: (LibraryItem, card: String) -> Unit,
    /** Focused item, or null when that card lost the focus. */
    val onFocus: (LibraryItem, card: String, focused: Boolean) -> Unit,
)

const val HERO_CARD = "hero"
private const val GAME_COLUMNS = 5
private const val APP_COLUMNS = 6
private const val ALL = "Todos"
private const val FAVORITES = "Favoritos"
private const val RECENT = "Recentes"
private const val ANDROID = "Android"

private fun groupOf(item: LibraryItem) = RomSystems.byId(item.system)?.label ?: ANDROID

@Composable
fun GamesHome(
    library: Library,
    filter: String?,
    onFilter: (String?) -> Unit,
    grid: LazyGridState,
    pageFocus: FocusRequester,
    returnTo: String?,
    actions: ItemActions,
    onSetup: () -> Unit,
) {
    val games = library.games
    if (games.isEmpty()) {
        if (library.loaded) EmptyLibrary(pageFocus, onSetup)
        return
    }
    val groups = remember(games) { games.map(::groupOf).distinct().sorted() }
    val recent = library.recent.mapNotNull { id -> games.firstOrNull { it.id == id } }
    val shown = when (filter) {
        null -> games
        RECENT -> recent
        FAVORITES -> games.filter { it.id in library.favorites }
        else -> games.filter { groupOf(it) == filter }
    }
    val hero = recent.firstOrNull()
    val first = if (hero != null) HERO_CARD else shown.firstOrNull()?.id
    val target = returnTo?.takeIf { id -> id == HERO_CARD || shown.any { it.id == id } } ?: first

    LazyVerticalGrid(
        columns = GridCells.Fixed(GAME_COLUMNS),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (hero != null) {
            item(key = HERO_CARD, span = { GridItemSpan(maxLineSpan) }) {
                HeroCard(hero, library.openGame?.id == hero.id, pageFocus.takeIf { target == HERO_CARD }, actions)
            }
        }
        item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOfNotNull(ALL, RECENT.takeIf { recent.size > 1 }, FAVORITES) + groups, key = { it }) { name ->
                    val selected = name == (filter ?: ALL)
                    Text(
                        name,
                        color = if (selected) ValhallaColors.OnSurface else ValhallaColors.Muted,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .background(
                                if (selected) ValhallaColors.SurfaceVariant else ValhallaColors.Surface,
                                RoundedCornerShape(12.dp),
                            )
                            .gamepadCard(onConfirm = { onFilter(name.takeIf { it != ALL }) })
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (shown.isEmpty()) {
            item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                Text("Nada aqui ainda. Aperte X em um jogo para marcar como favorito.", color = ValhallaColors.Muted)
            }
        }
        cards(shown, target, pageFocus, library.favorites, actions, ratio = 0.75f)
    }
}

@Composable
private fun EmptyLibrary(pageFocus: FocusRequester, onSetup: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Sua biblioteca está vazia", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Text(
            "Jogos Android instalados aparecem aqui sozinhos. Para jogos de console, " +
                "adicione a pasta de ROMs, com uma subpasta por console: snes, ps2, switch…",
            color = ValhallaColors.Muted,
        )
        PadButton("Adicionar jogos", onSetup, Modifier.focusRequester(pageFocus), ValhallaColors.PlayGreen)
    }
}

@Composable
private fun HeroCard(item: LibraryItem, isOpen: Boolean, focus: FocusRequester?, actions: ItemActions) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { actions.onFocus(item, HERO_CARD, it.hasFocus) }
            .background(ValhallaColors.SurfaceVariant, RoundedCornerShape(12.dp))
            .gamepadCard(
                onConfirm = { actions.onPlay(item, HERO_CARD) },
                onLongPress = { actions.onOptions(item, HERO_CARD) },
                focusRequester = focus,
            )
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(item, Modifier.width(76.dp).aspectRatio(0.75f).clip(RoundedCornerShape(8.dp)), showTitle = false)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (isOpen) "Jogo aberto" else "Continuar jogando", color = ValhallaColors.Accent, fontWeight = FontWeight.SemiBold)
            Text(
                item.title, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                color = ValhallaColors.OnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(if (isOpen) "▶  Voltar ao jogo" else "▶  Jogar", color = ValhallaColors.PlayGreen, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun LazyGridScope.cards(
    items: List<LibraryItem>,
    target: String?,
    pageFocus: FocusRequester,
    favorites: Set<String>,
    actions: ItemActions,
    ratio: Float,
) = items(items, key = { it.id }) { item ->
    Column(
        modifier = Modifier
            .onFocusChanged { actions.onFocus(item, item.id, it.hasFocus) }
            .background(ValhallaColors.Surface, RoundedCornerShape(12.dp))
            .gamepadCard(
                onConfirm = { actions.onPlay(item, item.id) },
                onLongPress = { actions.onOptions(item, item.id) },
                focusRequester = pageFocus.takeIf { item.id == target },
            )
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Cover(item, Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(8.dp)))
        Text(
            if (item.id in favorites) "★ ${item.title}" else item.title,
            color = ValhallaColors.OnSurface,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun AppsHome(
    library: Library,
    grid: LazyGridState,
    pageFocus: FocusRequester,
    returnTo: String?,
    actions: ItemActions,
) {
    val apps = library.apps
    val target = returnTo?.takeIf { id -> apps.any { it.id == id } } ?: apps.firstOrNull()?.id
    LazyVerticalGrid(
        columns = GridCells.Fixed(APP_COLUMNS),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cards(apps, target, pageFocus, library.favorites, actions, ratio = 1.25f)
    }
}

@Composable
fun SearchScreen(
    library: Library,
    pageFocus: FocusRequester,
    returnTo: String?,
    query: String,
    onQuery: (String) -> Unit,
    actions: ItemActions,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val words = RomFiles.searchable(query).split(' ').filter { it.isNotEmpty() }
    val found = if (words.isEmpty()) {
        emptyList()
    } else {
        (library.games + library.apps).filter { item ->
            val text = RomFiles.searchable("${item.title} ${groupOf(item)}")
            words.all { it in text }
        }
    }
    val returning = returnTo != null && found.any { it.id == returnTo }
    // Down must reach the first result; plain focus search prefers the rail.
    val firstResult = remember { FocusRequester() }
    val resultFocus = if (returning) pageFocus else firstResult
    fun toResults() {
        keyboard?.hide()
        if (found.isNotEmpty()) resultFocus.requestFocus()
    }
    Column(Modifier.fillMaxSize().padding(top = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            placeholder = { Text("Buscar jogo, app ou console") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { toResults() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .then(if (!returning) Modifier.focusRequester(pageFocus) else Modifier)
                // A text field keeps the D-pad for its cursor; give the
                // controller a way out and a way to bring the keyboard back.
                .onPreviewKeyEvent { event ->
                    val down = event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN
                    when (event.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            if (down) toResults()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER -> {
                            if (down) keyboard?.show()
                            true
                        }
                        else -> false
                    }
                },
        )
        if (words.isNotEmpty() && found.isEmpty()) {
            Text("Nenhum resultado.", color = ValhallaColors.Muted, modifier = Modifier.padding(24.dp))
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(APP_COLUMNS),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            cards(found, if (returning) returnTo else found.firstOrNull()?.id, resultFocus, library.favorites, actions, ratio = 0.9f)
        }
    }
}

@Composable
fun SettingsScreen(
    library: Library,
    launcher: GameLauncher,
    pageFocus: FocusRequester,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onArtFolder: () -> Unit,
    onRescan: () -> Unit,
    onSystem: (action: String) -> Unit,
) {
    var confirmRemoval by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Console", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SYSTEM_PAGES.forEach { (label, action) -> PadButton(label, { onSystem(action) }) }
        }
        Text("Jogos de console", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Text(
            "Escolha a pasta que tem uma subpasta por console: snes, ps2, switch… " +
                "O launcher só enxerga as pastas que você adicionar e nunca apaga arquivos.",
            color = ValhallaColors.Muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadButton("Adicionar pasta", onAddFolder, Modifier.focusRequester(pageFocus), ValhallaColors.PlayGreen)
            PadButton(if (library.scanning) "Atualizando…" else "Atualizar biblioteca", onRescan)
        }
        library.folders.forEach { folder ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    folderName(folder), color = ValhallaColors.OnSurface, modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                PadButton(
                    if (confirmRemoval == folder) "Confirmar: tirar da biblioteca" else "Tirar da biblioteca",
                    onClick = {
                        if (confirmRemoval == folder) onRemoveFolder(folder) else confirmRemoval = folder
                    },
                )
            }
        }
        Text("Capas", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Text(
            "Imagens em uma pasta covers ou images dentro de cada console são usadas sozinhas. " +
                "Se você usa o ES-DE, aponte para a pasta downloaded_media.",
            color = ValhallaColors.Muted,
        )
        PadButton(library.artFolder?.let { "Capas: ${folderName(it)}" } ?: "Escolher pasta de capas", onArtFolder)

        val systems = library.games.mapNotNull { RomSystems.byId(it.system) }.distinct()
        if (systems.isNotEmpty()) {
            Text("Emuladores", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        }
        systems.forEach { system ->
            val installed = remember(system, library.apps) { launcher.installedEmulators(system) }
            val chosen = installed.firstOrNull { it.label == library.preferredEmulator(system.id) } ?: installed.firstOrNull()
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(ValhallaColors.Surface, RoundedCornerShape(12.dp))
                    .gamepadCard(onConfirm = {
                        // A cycles through the emulators installed for it.
                        if (installed.size > 1) {
                            val next = installed[(installed.indexOf(chosen) + 1) % installed.size]
                            library.preferEmulator(system.id, next.label)
                        }
                    })
                    .padding(12.dp),
            ) {
                Text(
                    when {
                        chosen == null -> "${system.label}: instale ${system.emulators.joinToString(" ou ") { it.label }}"
                        installed.size > 1 -> "${system.label}: ${chosen.label}  (A troca)"
                        else -> "${system.label}: ${chosen.label}"
                    },
                    color = if (chosen == null) ValhallaColors.Warning else ValhallaColors.OnSurface,
                )
            }
        }
    }
}

/** Android's own pages; each action exists since long before our minSdk. */
private val SYSTEM_PAGES = listOf(
    "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
    "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
    "Som" to Settings.ACTION_SOUND_SETTINGS,
    "Tela" to Settings.ACTION_DISPLAY_SETTINGS,
    "Tudo" to Settings.ACTION_SETTINGS,
)

/** "…/tree/primary%3AROMs" → "Interno / ROMs". */
private fun folderName(tree: String): String {
    val id = android.net.Uri.decode(tree.substringAfterLast("/tree/"))
    val volume = if (id.startsWith("primary:")) "Interno" else "Cartão SD"
    return "$volume / ${id.substringAfter(':')}"
}
