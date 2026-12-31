package org.valhallaos.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.model.LibraryItem

/** LT and RT: whichever list is showing says here how it jumps. */
class LetterJump {
    /** There is a list to jump in: the footer says so. */
    var ready by mutableStateOf(false)
        internal set
    internal var go: (Int) -> Unit = {}
}

internal fun letterOf(title: String): Char =
    RomFiles.searchable(title).firstOrNull { it.isLetterOrDigit() }?.takeIf { it.isLetter() }?.uppercaseChar() ?: '#'

/** Where a jump from [at] lands: the next letter, or the start of this one and then of the one before. */
internal fun letterJump(letters: List<Char>, at: Int, step: Int): Int {
    if (letters.isEmpty()) return -1
    val here = at.coerceIn(letters.indices)
    fun startOf(index: Int): Int {
        var start = index
        while (start > 0 && letters[start - 1] == letters[index]) start--
        return start
    }
    if (step > 0) return (here..letters.lastIndex).firstOrNull { letters[it] != letters[here] } ?: here
    val start = startOf(here)
    return if (start < here || start == 0) start else startOf(start - 1)
}

/**
 * Jumps through [items], in the order they are shown. [landing] is the card
 * asked for, until it has the focus; the list gives it [pageFocus].
 */
@Composable
internal fun Letters(
    items: List<LibraryItem>, at: String?, landing: String?, grid: LazyGridState, pageFocus: FocusRequester,
    jump: LetterJump, onLanding: (String) -> Unit,
) {
    val letters = remember(items) { items.map { letterOf(it.title) } }
    val several = remember(letters) { letters.distinct().size > 1 }
    var shown by remember { mutableStateOf<Char?>(null) }
    var presses by remember { mutableIntStateOf(0) }
    SideEffect {
        jump.ready = several
        jump.go = { step ->
            val now = landing ?: at
            val to = letterJump(letters, items.indexOfFirst { it.id == now }.coerceAtLeast(0), step)
            if (several && to >= 0) {
                shown = letters[to]
                presses++
                if (items[to].id != now) onLanding(items[to].id)
            }
        }
    }
    DisposableEffect(jump) {
        onDispose {
            jump.ready = false
            jump.go = {}
        }
    }
    LaunchedEffect(landing) {
        val index = items.indexOfFirst { it.id == landing }
        if (index < 0) return@LaunchedEffect
        grid.scrollToItem(index)
        for (attempt in 1..10) {
            withFrameNanos { }
            if (runCatching { pageFocus.requestFocus() }.isSuccess) break
        }
    }
    LaunchedEffect(presses) {
        delay(LETTER_MS)
        shown = null
    }
    shown?.let { letter ->
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Box(Modifier.size(92.dp).background(Color(0xE6040D18), RoundedCornerShape(CORNER)), Alignment.Center) {
                Text(letter.toString(), color = Color.White, fontSize = 52.sp, lineHeight = 58.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}

private const val LETTER_MS = 700L
