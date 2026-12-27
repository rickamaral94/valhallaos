package org.valhallaos.launcher.ui

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.game.GamePrefs
import org.valhallaos.launcher.game.describe
import org.valhallaos.launcher.game.tvOf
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

/** The same game is on the shelf and in the grid: two cards, two names. */
private fun shelfCard(item: LibraryItem) = "shelf:${item.id}"

val PAGE_MARGIN = 40.dp
private val CARD_RADIUS = 12.dp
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
    val target = returnTo?.takeIf { id ->
        shown.any { it.id == id } || hero != null && (id == HERO_CARD || recent.any { shelfCard(it) == id })
    } ?: first

    LibraryGrid(GAME_COLUMNS, grid) {
        if (hero != null) {
            item(key = HERO_CARD, span = { GridItemSpan(maxLineSpan) }) {
                Shelf(recent, library.openGame?.id == hero.id, target, pageFocus, actions)
            }
        }
        item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(
                modifier = Modifier.bleed(),
                contentPadding = PaddingValues(horizontal = PAGE_MARGIN, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(listOfNotNull(ALL, RECENT.takeIf { recent.size > 1 }, FAVORITES) + groups, key = { it }) { name ->
                    PadButton(
                        name, { onFilter(name.takeIf { it != ALL }) },
                        selected = name == (filter ?: ALL), compact = true,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGrid(columns: Int, state: LazyGridState, content: LazyGridScope.() -> Unit) {
    val margin = with(LocalDensity.current) { 28.dp.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(margin) { RoomyScroll(margin) }) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 14.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            content = content,
        )
    }
}

/** Lets a row inside the padded grid scroll out to the screen's edges. */
private fun Modifier.bleed() = layout { measurable, constraints ->
    val extra = (PAGE_MARGIN * 2).roundToPx()
    val row = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, row.height) { row.place(-extra / 2, 0) }
}

/** What was played last, wide; then the ones before it. */
@Composable
private fun Shelf(
    recent: List<LibraryItem>,
    isOpen: Boolean,
    target: String?,
    pageFocus: FocusRequester,
    actions: ItemActions,
) {
    LazyRow(
        modifier = Modifier.bleed(),
        contentPadding = PaddingValues(horizontal = PAGE_MARGIN, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        itemsIndexed(recent, key = { _, item -> item.id }) { index, item ->
            if (index == 0) {
                HeroCard(item, isOpen, pageFocus.takeIf { target == HERO_CARD }, actions)
            } else {
                val card = shelfCard(item)
                Tile(
                    item, card, pageFocus.takeIf { target == card }, actions,
                    Modifier.height(SHELF_HEIGHT).aspectRatio(0.75f), caption = null,
                )
            }
        }
    }
}

private val SHELF_HEIGHT = 204.dp

@Composable
private fun EmptyLibrary(pageFocus: FocusRequester, onSetup: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = PAGE_MARGIN),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            "Sua biblioteca\nestá vazia", fontSize = 40.sp, lineHeight = 42.sp,
            fontWeight = FontWeight.ExtraBold, color = ValhallaColors.OnSurface,
        )
        Text(
            "Jogos Android instalados aparecem aqui sozinhos. Para jogos de console, " +
                "adicione a pasta de ROMs, com uma subpasta por console: snes, ps2, switch…",
            color = ValhallaColors.Muted,
            modifier = Modifier.widthIn(max = 460.dp),
        )
        PadButton("Adicionar jogos", onSetup, Modifier.focusRequester(pageFocus), play = true)
    }
}

@Composable
private fun HeroCard(item: LibraryItem, isOpen: Boolean, focus: FocusRequester?, actions: ItemActions) {
    val art = rememberArtwork(item)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .width(478.dp)
            .height(SHELF_HEIGHT)
            .onFocusChanged { actions.onFocus(item, HERO_CARD, it.hasFocus) }
            .focusHighlight(focused, CARD_RADIUS, tintFor(item, art).main, grow = 1.02f)
            .clip(RoundedCornerShape(CARD_RADIUS))
            .background(ValhallaColors.Background)
            .padClickable(
                interactionSource,
                onConfirm = { actions.onPlay(item, HERO_CARD) },
                onLongPress = { actions.onOptions(item, HERO_CARD) },
                focusRequester = focus,
            ),
    ) {
        ArtLight(item, art, Modifier.fillMaxSize(), alpha = 0.75f)
        Box(Modifier.fillMaxSize().background(HERO_SHADE))
        Row(Modifier.fillMaxSize()) {
            Cover(item, art, Modifier.fillMaxHeight().aspectRatio(0.75f), showTitle = false)
            Column(Modifier.fillMaxSize().padding(start = 22.dp, end = 18.dp, top = 18.dp, bottom = 18.dp)) {
                Text(
                    if (isOpen) "Jogo aberto" else "Continuar jogando",
                    color = if (isOpen) ValhallaColors.PlayBright else ValhallaColors.OnSurface,
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
                Text(
                    item.title, fontSize = 28.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold,
                    color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(groupOf(item), color = ValhallaColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.weight(1f))
                Text(
                    if (isOpen) "▶  Voltar ao jogo" else "▶  Jogar",
                    color = if (focused) ValhallaColors.Background else Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .background(
                            if (focused) ValhallaColors.PlayBright else ValhallaColors.PlayGreen,
                            RoundedCornerShape(20.dp),
                        )
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        }
    }
}

private val HERO_SHADE = Brush.horizontalGradient(listOf(Color(0x66000000), Color(0x99000000)))

/** A picture that is one focus stop, with its name under it. */
@Composable
private fun Tile(
    item: LibraryItem,
    card: String,
    focus: FocusRequester?,
    actions: ItemActions,
    coverSize: Modifier,
    caption: String?,
) {
    val art = rememberArtwork(item)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Column(
        modifier = Modifier
            .zIndex(if (focused) 1f else 0f)
            .onFocusChanged { actions.onFocus(item, card, it.hasFocus) }
            .padClickable(
                interactionSource,
                onConfirm = { actions.onPlay(item, card) },
                onLongPress = { actions.onOptions(item, card) },
                focusRequester = focus,
            )
            .then(if (caption == null) Modifier.semantics { contentDescription = item.title } else Modifier),
    ) {
        Box(coverSize.focusHighlight(focused, CARD_RADIUS, tintFor(item, art).main)) {
            Cover(item, art, Modifier.fillMaxSize().clip(RoundedCornerShape(CARD_RADIUS)))
        }
        if (caption != null) {
            Text(
                caption,
                color = if (focused) Color.White else ValhallaColors.OnSurface.copy(alpha = 0.86f),
                fontSize = 13.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            if (item.isGame) Text(groupOf(item), color = ValhallaColors.Muted, fontSize = 12.sp, maxLines = 1)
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
    Tile(
        item, item.id, pageFocus.takeIf { item.id == target }, actions,
        Modifier.fillMaxWidth().aspectRatio(ratio),
        caption = if (item.id in favorites) "★ ${item.title}" else item.title,
    )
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
    LibraryGrid(APP_COLUMNS, grid) {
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
            shape = CircleShape,
            textStyle = LocalTextStyle.current,
            placeholder = { Text("Buscar jogo, app ou console") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { toResults() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_MARGIN)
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
            Text("Nenhum resultado.", color = ValhallaColors.Muted, modifier = Modifier.padding(horizontal = PAGE_MARGIN, vertical = 20.dp))
        }
        LibraryGrid(APP_COLUMNS, rememberLazyGridState()) {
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
    tools: GamePrefs,
    onOverlayPermission: () -> Unit,
) {
    var confirmRemoval by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = PAGE_MARGIN, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Group("Console") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SYSTEM_PAGES.forEach { (label, action) -> PadButton(label, { onSystem(action) }) }
            }
        }
        val tv = rememberTv()
        Group("TV e transmissão", tv?.let { "Ligada: $it" } ?: "Nenhuma TV conectada. Ligue pelo USB-C ou transmita sem fio.") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PadButton("Jogos na TV: " + if (tools.directToTv) "direto" else "espelhar", tools::toggleDirectToTv)
                PadButton("Tela do Odin durante o jogo: " + if (tools.panelOffOnTv) "apagada" else "ligada", tools::togglePanelOffOnTv)
                PadButton("Transmitir…", { onSystem(Settings.ACTION_CAST_SETTINGS) })
            }
            Text(
                "Direto abre o jogo na resolução da TV; se ele não aceitar, use espelhar. " +
                    "Apagar a tela só funciona na ROM Valhalla, com a TV no cabo, e ela volta sozinha se o cabo sair.",
                color = ValhallaColors.Muted, fontSize = 14.sp,
            )
        }
        if (!canDrawOverGames()) {
            Group("Painel durante o jogo", "O painel de FPS e o editor de toques precisam de permissão para aparecer sobre os jogos.") {
                PadButton("Permitir…", onOverlayPermission)
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            var asked by remember { mutableStateOf(false) }
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked = true }
            val granted = LocalContext.current.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (!granted && !asked) {
                Group("Atalhos durante o jogo", "Com um aviso na barra do Android dá para trocar o painel e posicionar toques sem sair do jogo.") {
                    PadButton("Permitir aviso", { ask.launch(Manifest.permission.POST_NOTIFICATIONS) })
                }
            }
        }
        Group(
            "Jogos de console",
            "Escolha a pasta que tem uma subpasta por console: snes, ps2, switch… " +
                "O launcher só enxerga as pastas que você adicionar e nunca apaga arquivos.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PadButton("Adicionar pasta", onAddFolder, Modifier.focusRequester(pageFocus), play = true)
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
        }
        Group(
            "Capas",
            "Imagens em uma pasta covers ou images dentro de cada console são usadas sozinhas. " +
                "Se você usa o ES-DE, aponte para a pasta downloaded_media.",
        ) {
            PadButton(library.artFolder?.let { "Capas: ${folderName(it)}" } ?: "Escolher pasta de capas", onArtFolder)
        }
        val systems = library.games.mapNotNull { RomSystems.byId(it.system) }.distinct()
        if (systems.isNotEmpty()) {
            Group("Emuladores") {
                systems.forEach { system ->
                    val installed = remember(system, library.apps) { launcher.installedEmulators(system) }
                    val chosen = installed.firstOrNull { it.label == library.preferredEmulator(system.id) }
                        ?: installed.firstOrNull()
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .gamepadCard(radius = 12.dp, grow = 1.01f, onConfirm = {
                                // A cycles through the emulators installed for it.
                                if (installed.size > 1) {
                                    val next = installed[(installed.indexOf(chosen) + 1) % installed.size]
                                    library.preferEmulator(system.id, next.label)
                                }
                            })
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(system.label, Modifier.weight(1f), color = ValhallaColors.OnSurface, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                chosen == null -> "Instale ${system.emulators.joinToString(" ou ") { it.label }}"
                                installed.size > 1 -> "${chosen.label}  (A troca)"
                                else -> chosen.label
                            },
                            color = if (chosen == null) ValhallaColors.Warning else ValhallaColors.Muted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, help: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color(0x0DFFFFFF), RoundedCornerShape(20.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        if (help != null) Text(help, color = ValhallaColors.Muted, fontSize = 14.sp)
        content()
    }
}

/** The connected TV in words, followed live. */
@Composable
private fun rememberTv(): String? {
    val context = LocalContext.current
    var tv by remember { mutableStateOf(tvOf(context)?.describe()) }
    DisposableEffect(context) {
        val displays = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = onDisplayChanged(id)
            override fun onDisplayRemoved(id: Int) = onDisplayChanged(id)
            override fun onDisplayChanged(id: Int) {
                tv = tvOf(context)?.describe()
            }
        }
        displays.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    return tv
}

/** Asked again every time the person comes back from Android's settings. */
@Composable
private fun canDrawOverGames(): Boolean {
    val context = LocalContext.current
    val state by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    return remember(state) { Settings.canDrawOverlays(context) }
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
