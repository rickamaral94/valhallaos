package org.valhallaos.launcher.ui

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.data.isNative
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.ui.theme.LocalAccent
import org.valhallaos.launcher.ui.theme.ValhallaColors
import kotlin.math.abs

/** What a library page can do with an item. [card] says where focus returns. */
class ItemActions(
    val onPlay: (LibraryItem, card: String) -> Unit,
    val onOptions: (LibraryItem, card: String) -> Unit,
    /** Focused item, or null when that card lost the focus. */
    val onFocus: (LibraryItem, card: String, focused: Boolean) -> Unit,
)

enum class HomeTab(val label: String) { FAVORITES("Favoritos"), PLATFORMS("Plataformas"), APPS("Aplicativos") }

enum class LibraryTab(val label: String) {
    ALL("Todos"), NATIVE("Nativos"), EMULATED("Emulados"), FAVORITES("Favoritos"), PLATFORMS("Plataformas"),
    STORED("Guardados"),
}

/** The stored files get a tab only while there are any. */
internal fun libraryTabs(library: Library, current: LibraryTab) =
    LibraryTab.entries.filter { it != LibraryTab.STORED || it == current || library.stored.isNotEmpty() }

val PAGE_MARGIN = 20.dp
private const val GAME_COLUMNS = 7
private const val APP_COLUMNS = 6
private const val SHELF_MAX = 10
private const val NATIVE = "Nativos"

/** The same game is on the shelf and in the strip: two cards, two names. */
private fun shelfCard(item: LibraryItem) = "shelf:${item.id}"
private fun stripCard(item: LibraryItem) = "strip:${item.id}"
internal fun platformCard(name: String) = "platform:$name"

internal fun groupOf(item: LibraryItem) = RomSystems.byId(item.system)?.label ?: if (item.isNative) NATIVE else "Emuladores"

private fun count(games: Int) = if (games == 1) "1 jogo" else "$games jogos"

/** One wide picture of the home page's lower row. */
private class StripEntry(
    val card: String, val item: LibraryItem, val label: String, val detail: String,
    /** The picture stands for a group: X has nothing to open. */
    val group: Boolean, val open: () -> Unit,
)

/** Last played, large, with the rest beside it; under them, one row to jump from. */
@Composable
fun HomeScreen(
    library: Library,
    tab: HomeTab,
    onTab: (HomeTab) -> Unit,
    pageFocus: FocusRequester,
    returnTo: String?,
    actions: ItemActions,
    emulatorOf: (LibraryItem) -> String?,
    onPlatform: (String) -> Unit,
    onSetup: () -> Unit,
) {
    val games = library.games
    if (games.isEmpty()) {
        if (library.loaded) EmptyLibrary(pageFocus, onSetup)
        return
    }
    val recent = remember(games, library.recent) {
        library.recent.mapNotNull { id -> games.firstOrNull { it.id == id } }
    }
    val shelf = recent.ifEmpty { games.take(SHELF_MAX) }
    val strip = remember(tab, games, library.apps, library.favorites) {
        when (tab) {
            HomeTab.FAVORITES -> games.filter { it.id in library.favorites }.map {
                StripEntry(stripCard(it), it, it.title, groupOf(it), false) { actions.onPlay(it, stripCard(it)) }
            }
            HomeTab.PLATFORMS -> games.groupBy(::groupOf).toSortedMap().map { (name, inside) ->
                val face = inside.firstOrNull { it.panorama != null } ?: inside.firstOrNull { it.cover != null } ?: inside.first()
                StripEntry(platformCard(name), face, name, count(inside.size), true) { onPlatform(name) }
            }
            HomeTab.APPS -> library.apps.map {
                StripEntry(stripCard(it), it, it.title, "", false) { actions.onPlay(it, stripCard(it)) }
            }
        }
    }
    // Where the focus starts: the card it left from, else the one it was on.
    var landing by remember { mutableStateOf(returnTo) }
    var selectedId by remember { mutableStateOf(shelf.firstOrNull { shelfCard(it) == returnTo }?.id) }
    var inStrip by remember { mutableStateOf(false) }
    val selected = shelf.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val target = landing?.takeIf { card -> strip.any { it.card == card } || shelf.any { shelfCard(it) == card } }
        ?: strip.firstOrNull()?.card?.takeIf { inStrip }
        ?: shelfCard(shelf[selected])

    Column(Modifier.fillMaxSize()) {
        Text(
            if (recent.isEmpty()) "Seus jogos" else "Jogos recentes",
            Modifier.padding(start = PAGE_MARGIN, top = 2.dp, bottom = 7.dp),
            color = Color.White, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold,
        )
        Shelf(
            shelf, selected, library.openGame?.id, target, pageFocus, library.favorites, emulatorOf,
            ItemActions(actions.onPlay, actions.onOptions) { item, card, focused ->
                if (focused) {
                    selectedId = item.id
                    landing = null
                    inStrip = false
                }
                actions.onFocus(item, card, focused)
            },
        )
        TabStrip(
            HomeTab.entries.map { it.label }, tab.ordinal, { onTab(HomeTab.entries[it]) },
            Modifier.padding(start = PAGE_MARGIN, top = 5.dp, bottom = 5.dp),
        )
        if (strip.isEmpty()) {
            Note(
                if (tab == HomeTab.FAVORITES) "Nada aqui ainda. Aperte X em um jogo e escolha Favoritar." else "Nada aqui ainda.",
                Modifier.padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
            )
        } else {
            androidx.compose.runtime.key(tab) {
                val row = rememberLazyListState(strip.indexOfFirst { it.card == target }.coerceAtLeast(0))
                LazyRow(
                    Modifier.fillMaxWidth().weight(1f), state = row,
                    contentPadding = PaddingValues(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 3.dp, bottom = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    itemsIndexed(strip, key = { _, entry -> entry.card }) { _, entry ->
                        StripTile(entry, pageFocus.takeIf { entry.card == target }, { actions.onOptions(entry.item, entry.card) }) { focused ->
                            if (focused) {
                                landing = null
                                inStrip = true
                            }
                            if (!entry.group) actions.onFocus(entry.item, entry.card, focused)
                        }
                    }
                }
            }
        }
    }
}

private val BIG_W = 180.dp
private val BIG_H = 239.dp
private val SMALL_W = 118.dp
private val SMALL_H = 174.dp
private val SMALL_TOP = 13.dp
private val SHELF_GAP = 8.dp

/** The selected card is the large one and always stands at the left; its name is beside it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Shelf(
    shelf: List<LibraryItem>,
    selected: Int,
    openId: String?,
    target: String,
    pageFocus: FocusRequester,
    favorites: Set<String>,
    emulatorOf: (LibraryItem) -> String?,
    actions: ItemActions,
) = BoxWithConstraints(Modifier.fillMaxWidth().height(BIG_H + 4.dp)) {
    val row = rememberLazyListState(selected)
    // One movement for both the sizes and the scroll: a card that shrinks to the left of the selected
    // one while the row scrolls by itself takes it past its place, and it jumps back at the end.
    val place = remember { Animatable(selected.toFloat()) }
    val density = LocalDensity.current
    fun widthAt(near: Float) = lerp(SMALL_W, BIG_W, near)
    LaunchedEffect(selected, shelf.getOrNull(selected)?.id) {
        place.animateTo(selected.toFloat(), tween(220)) {
            val first = value.toInt().coerceIn(0, shelf.lastIndex)
            val gone = value - first
            row.requestScrollToItem(first, with(density) { ((widthAt(1f - gone) + SHELF_GAP) * gone).roundToPx() })
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides Still) {
        LazyRow(
            Modifier.fillMaxSize(), state = row,
            contentPadding = PaddingValues(start = PAGE_MARGIN, end = (maxWidth - PAGE_MARGIN - BIG_W).coerceAtLeast(PAGE_MARGIN), top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(SHELF_GAP),
        ) {
            itemsIndexed(shelf, key = { _, item -> item.id }) { index, item ->
                val size = (1f - abs(index - place.value)).coerceAtLeast(0f)
                val card = shelfCard(item)
                Tile(
                    item, card, pageFocus.takeIf { target == card }, actions, item.id in favorites,
                    Modifier.padding(top = lerp(SMALL_TOP, 0.dp, size)).size(widthAt(size), lerp(SMALL_H, BIG_H, size)),
                    says = if (item.id == openId) "${item.title}, jogo aberto: Voltar ao jogo" else item.title,
                )
            }
        }
    }
    val item = shelf[selected]
    val emulator = remember(item.id, item.system) { emulatorOf(item) }
    Column(Modifier.padding(start = PAGE_MARGIN + BIG_W + 9.dp, top = SMALL_TOP + SMALL_H + 7.dp, end = PAGE_MARGIN)) {
        Text(
            item.title, color = Color.White, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (item.id == openId) "Jogo aberto. Aperte A para voltar a ele." else listOfNotNull(groupOf(item), emulator).joinToString("  ·  "),
            color = if (item.id == openId) ValhallaColors.PlayBright else Color(0xFFD5E4EF), fontSize = 13.sp, maxLines = 1,
        )
    }
}

/** The shelf scrolls by itself, to the selected card. */
@OptIn(ExperimentalFoundationApi::class)
private object Still : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

@Composable
private fun StripTile(entry: StripEntry, focus: FocusRequester?, onOptions: () -> Unit, onFocus: (Boolean) -> Unit) {
    val art = rememberArtwork(entry.item)
    val wide = rememberPanorama(entry.item.panorama)
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.width(205.dp).fillMaxHeight()
            .onFocusChanged { onFocus(it.hasFocus) }
            .focusHighlight(focused)
            .clip(RoundedCornerShape(CORNER))
            .background(ValhallaColors.Panel)
            .padClickable(interactionSource, entry.open, onOptions.takeIf { !entry.group }, focus) { focused = it },
    ) {
        val icon = !entry.item.isGame || entry.item.cover == null && entry.item.packageName != null
        when {
            wide != null -> Image(wide, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            art != null && !icon ->
                Image(art.picture, null, Modifier.fillMaxSize(), alignment = BiasAlignment(0f, -.35f), contentScale = ContentScale.Crop)
            else -> ArtLight(entry.item, art, Modifier.fillMaxSize(), alpha = .55f)
        }
        Box(Modifier.fillMaxSize().background(STRIP_SHADE))
        if (icon && art != null) {
            Image(art.picture, null, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 9.dp).size(34.dp))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 7.dp)) {
            Text(entry.label, color = Color.White, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (entry.detail.isNotEmpty()) Text(entry.detail, color = Color(0xFFD5E4EF), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
        }
    }
}

private val STRIP_SHADE = Brush.verticalGradient(.25f to Color.Transparent, 1f to Color(0xE6040D18))

/** Every game: all, the favourites, or one console at a time. */
@Composable
fun LibraryScreen(
    library: Library,
    tab: LibraryTab,
    onTab: (LibraryTab) -> Unit,
    platform: String?,
    onPlatform: (String) -> Unit,
    grid: LazyGridState,
    pageFocus: FocusRequester,
    returnTo: String?,
    actions: ItemActions,
    onSetup: () -> Unit,
) {
    val games = library.games
    if (games.isEmpty() && library.stored.isEmpty()) {
        if (library.loaded) EmptyLibrary(pageFocus, onSetup)
        return
    }
    val shown = remember(games, library.stored, library.favorites, tab, platform) {
        when {
            platform != null -> games.filter { groupOf(it) == platform }
            tab == LibraryTab.STORED -> library.stored
            tab == LibraryTab.NATIVE -> games.filter { it.isNative }
            tab == LibraryTab.EMULATED -> games.filter { !it.isNative }
            tab == LibraryTab.FAVORITES -> games.filter { it.id in library.favorites }
            else -> games
        }
    }
    var marked by remember(tab, platform) { mutableStateOf<LibraryItem?>(null) }
    val listing = tab == LibraryTab.PLATFORMS && platform == null && games.isNotEmpty()
    val tabs = libraryTabs(library, tab)
    Column(Modifier.fillMaxSize()) {
        PageTitle(
            platform ?: "Biblioteca",
            marked?.takeUnless { listing }?.let { "${it.title}  ·  ${groupOf(it)}" } ?: count(shown.size),
            Modifier.padding(horizontal = PAGE_MARGIN),
        )
        TabStrip(
            tabs.map { it.label }, tabs.indexOf(tab), { onTab(tabs[it]) },
            Modifier.padding(start = PAGE_MARGIN, bottom = 3.dp),
        )
        if (listing) {
            val groups = remember(games) { games.groupingBy(::groupOf).eachCount().toSortedMap().toList() }
            val target = groups.firstOrNull { platformCard(it.first) == returnTo } ?: groups.first()
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                groups.forEach { group ->
                    OptionRow(group.first, { onPlatform(group.first) }, count(group.second), focus = pageFocus.takeIf { group == target }, opens = true)
                }
            }
            return@Column
        }
        if (shown.isEmpty()) {
            Note(
                when (tab) {
                    LibraryTab.NATIVE -> "Nada aqui ainda. Jogos que rodam direto no console, sem emulador, aparecem aqui."
                    LibraryTab.EMULATED -> "Nada aqui ainda. Adicione sua pasta de jogos em Configurações, Biblioteca."
                    LibraryTab.STORED -> "Nenhum jogo guardado."
                    else -> "Nada aqui ainda. Aperte X em um jogo e escolha Favoritar."
                },
                Modifier.padding(horizontal = PAGE_MARGIN, vertical = 14.dp),
            )
        }
        val target = shown.firstOrNull { it.id == returnTo }?.id ?: shown.firstOrNull()?.id
        val marking = ItemActions(actions.onPlay, actions.onOptions) { item, card, focused ->
            if (focused) marked = item
            actions.onFocus(item, card, focused)
        }
        // New cards for each tab: one that stayed would not say again that it has the focus.
        androidx.compose.runtime.key(tab, platform) {
            LibraryGrid(GAME_COLUMNS, grid) {
                items(shown, key = { it.id }) { item ->
                    Tile(
                        item, item.id, pageFocus.takeIf { item.id == target }, marking, item.id in library.favorites,
                        Modifier.fillMaxWidth().aspectRatio(.72f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGrid(columns: Int, state: LazyGridState, content: LazyGridScope.() -> Unit) {
    val margin = with(LocalDensity.current) { 14.dp.toPx() }
    CompositionLocalProvider(LocalBringIntoViewSpec provides remember(margin) { RoomyScroll(margin) }) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PAGE_MARGIN, end = PAGE_MARGIN, top = 8.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
private fun EmptyLibrary(pageFocus: FocusRequester, onSetup: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = PAGE_MARGIN * 2),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            "Sua biblioteca está vazia", fontSize = 32.sp, lineHeight = 36.sp,
            fontWeight = FontWeight.Bold, color = Color.White,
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

/** A cover that is one focus stop. */
@Composable
private fun Tile(
    item: LibraryItem,
    card: String,
    focus: FocusRequester?,
    actions: ItemActions,
    favorite: Boolean,
    coverSize: Modifier,
    says: String = item.title,
) {
    val art = rememberArtwork(item)
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    Box(
        coverSize
            .zIndex(if (focused) 1f else 0f)
            .onFocusChanged { actions.onFocus(item, card, it.hasFocus) }
            .focusHighlight(focused)
            .padClickable(
                interactionSource,
                onConfirm = { actions.onPlay(item, card) },
                onLongPress = { actions.onOptions(item, card) },
                focusRequester = focus,
            ) { focused = it }
            .semantics {
                contentDescription = if (favorite) "★ $says" else says
                if (item.isNative) stateDescription = "Nativo"
            },
    ) {
        Cover(item, art, Modifier.fillMaxSize().clip(RoundedCornerShape(CORNER)))
        if (item.isNative) {
            Text(
                "NATIVO",
                Modifier.align(Alignment.TopStart).padding(5.dp).background(Color(0xD9040D18), RoundedCornerShape(CORNER))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold,
            )
        }
        if (favorite) {
            GlyphIcon(
                Glyph.STAR, 14.dp, LocalAccent.current,
                Modifier.align(Alignment.TopEnd).padding(5.dp).background(Color(0xB3040D18), RoundedCornerShape(CORNER)).padding(3.dp),
            )
        }
    }
}

/** An icon and its name on a flat panel. */
@Composable
private fun AppTile(item: LibraryItem, focus: FocusRequester?, actions: ItemActions) {
    val art = rememberArtwork(item)
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().height(104.dp)
            .onFocusChanged { actions.onFocus(item, item.id, it.hasFocus) }
            .focusHighlight(focused)
            .background(if (focused) Color(0xFF1B3B54) else ValhallaColors.Panel, RoundedCornerShape(CORNER))
            .padClickable(interactionSource, { actions.onPlay(item, item.id) }, { actions.onOptions(item, item.id) }, focus) { focused = it }
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        if (art != null) {
            Image(art.picture, null, Modifier.size(50.dp).clip(RoundedCornerShape(11.dp)))
        } else {
            Box(Modifier.size(50.dp).background(tintFor(item, null).main, RoundedCornerShape(11.dp)))
        }
        Text(
            item.title, color = Color.White, fontSize = 13.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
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
    Column(Modifier.fillMaxSize()) {
        PageTitle(
            "Aplicativos", if (apps.size == 1) "1 aplicativo" else "${apps.size} aplicativos",
            Modifier.padding(horizontal = PAGE_MARGIN).padding(bottom = 4.dp),
        )
        if (apps.isEmpty()) Note("Nenhum aplicativo disponível.", Modifier.padding(PAGE_MARGIN))
        LibraryGrid(APP_COLUMNS, grid) {
            items(apps, key = { it.id }) { AppTile(it, pageFocus.takeIf { _ -> it.id == target }, actions) }
        }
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
    val index = remember(library.games, library.apps) {
        (library.games + library.apps).map { it to RomFiles.searchable("${it.title} ${groupOf(it)}") }
    }
    val found = remember(index, query) {
        val words = RomFiles.searchable(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) emptyList() else index.mapNotNull { (item, text) ->
            item.takeIf { words.all { word -> word in text } }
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
    Column(Modifier.fillMaxSize().padding(top = 6.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            shape = RoundedCornerShape(CORNER),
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
        if (query.isNotBlank() && found.isEmpty()) {
            Text("Nenhum resultado.", color = ValhallaColors.Muted, modifier = Modifier.padding(horizontal = PAGE_MARGIN, vertical = 20.dp))
        }
        LibraryGrid(GAME_COLUMNS, rememberLazyGridState()) {
            val first = if (returning) returnTo else found.firstOrNull()?.id
            items(found, key = { it.id }) { item ->
                val focus = resultFocus.takeIf { item.id == first }
                if (item.isGame) {
                    Tile(item, item.id, focus, actions, item.id in library.favorites, Modifier.fillMaxWidth().aspectRatio(.72f))
                } else {
                    AppTile(item, focus, actions)
                }
            }
        }
    }
}
