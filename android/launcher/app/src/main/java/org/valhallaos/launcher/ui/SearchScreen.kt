package org.valhallaos.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.ui.theme.ValhallaColors

private val SEARCH_KEYS = listOf("abcdef", "ghijkl", "mnopqr", "stuvwx", "yz1234", "567890")
private const val RESULT_COLUMNS = 4
private const val SEARCH_MAX = 40

/** Titles that start with what was typed, then those with a word that does, then the rest. */
internal fun searchRank(text: String, words: List<String>): Int = when {
    text.startsWith(words.first()) -> 0
    words.all { text.startsWith(it) || " $it" in text } -> 1
    else -> 2
}

/**
 * Letters on the left, what they find on the right, as on a console. Android's
 * keyboard covers half the screen and does not follow the controller: it only
 * comes for who touches the text.
 */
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
    val focus = LocalFocusManager.current
    val field = remember { FocusRequester() }
    var typing by remember { mutableStateOf(false) } // on Android's keyboard
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        withFrameNanos { }
        if (runCatching { field.requestFocus() }.isSuccess) keyboard?.show()
    }
    var typed by remember { mutableStateOf(false) }
    val index = remember(library.games, library.apps) {
        (library.games + library.apps).map { it to RomFiles.searchable("${it.title} ${groupOf(it)}") }
    }
    val words = remember(query) { RomFiles.searchable(query).split(' ').filter { it.isNotEmpty() } }
    val found = remember(index, words, library.recent) {
        if (words.isEmpty()) {
            library.recent.mapNotNull { id -> library.games.firstOrNull { it.id == id } }
        } else {
            index.filter { (_, text) -> words.all { it in text } }.sortedBy { (_, text) -> searchRank(text, words) }.map { it.first }
        }
    }
    val returning = returnTo != null && found.any { it.id == returnTo }
    val grid = rememberLazyGridState()
    LaunchedEffect(words) { if (!returning) grid.scrollToItem(0) }

    Row(Modifier.fillMaxSize().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.width(272.dp).fillMaxHeight().padding(start = PAGE_MARGIN), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                OutlinedTextField(
                    value = query,
                    onValueChange = { onQuery(it.take(SEARCH_MAX)) },
                    singleLine = true,
                    shape = RoundedCornerShape(CORNER),
                    placeholder = { Text("Buscar jogo ou console", maxLines = 1) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                        .focusRequester(field)
                        .onFocusChanged {
                            if (typed && !it.hasFocus) typing = false
                            typed = it.hasFocus
                        }
                        .focusProperties { canFocus = typing }
                        // Back to the controller: its letters take the place of Android's.
                        .onPreviewKeyEvent { event ->
                            val moves = event.nativeKeyEvent.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER
                            if (moves && event.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                keyboard?.hide()
                                focus.clearFocus()
                            }
                            moves
                        },
                )
                if (!typing) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { typing = true } })
            }
            if (!typing) {
                fun add(text: String) = onQuery((query + text).take(SEARCH_MAX))
                SEARCH_KEYS.forEachIndexed { line, keys ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        keys.forEachIndexed { at, key ->
                            PadKey(key.uppercase(), "Tecla $key", pageFocus.takeIf { !returning && line == 0 && at == 0 }) { add(key.toString()) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PadKey("Espaço", "Espaço") { if (query.isNotEmpty()) add(" ") }
                    PadKey("Apagar", "Apagar", on = query.isNotEmpty()) { onQuery(query.dropLast(1)) }
                    PadKey("Limpar", "Limpar", on = query.isNotEmpty()) { onQuery("") }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                when {
                    words.isEmpty() -> if (found.isEmpty()) "" else "Jogos recentes"
                    found.isEmpty() -> "Nenhum resultado."
                    found.size == 1 -> "1 resultado"
                    else -> "${found.size} resultados"
                },
                Modifier.padding(start = PAGE_MARGIN, top = 2.dp), color = ValhallaColors.Muted, fontSize = 14.sp, lineHeight = 18.sp,
            )
            LibraryGrid(RESULT_COLUMNS, grid) {
                items(found, key = { it.id }) { item ->
                    val back = pageFocus.takeIf { returning && item.id == returnTo }
                    if (item.isGame) {
                        Tile(item, item.id, back, actions, item.id in library.favorites, Modifier.fillMaxWidth().aspectRatio(.72f))
                    } else {
                        AppTile(item, back, actions)
                    }
                }
            }
        }
    }
}
