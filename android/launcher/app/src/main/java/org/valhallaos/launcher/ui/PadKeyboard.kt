package org.valhallaos.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val LAYERS = listOf(
    listOf("1234567890", "qwertyuiop", "asdfghjkl-", "zxcvbnm._@"),
    listOf("1234567890", "QWERTYUIOP", "ASDFGHJKL-", "ZXCVBNM._@"),
    // With the two above, every character a Wi-Fi password may have.
    listOf("!\"#$%&'()*", "+,-./:;<=>", "?@[\\]^_`{|", "}~"),
)

/** Typing with the controller, or touch. What is typed stays visible, as on a TV. */
@Composable
internal fun PadKeyboard(text: String, onText: (String) -> Unit, max: Int, first: FocusRequester, done: String, ready: Boolean, onDone: () -> Unit) {
    var layer by remember { mutableIntStateOf(0) }
    // The row that opened this is gone, and Android gives its focus to whatever is near.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(42.dp).background(Color(0xFF0A1B2B), RoundedCornerShape(CORNER)).padding(horizontal = 14.dp), Alignment.CenterStart) {
            Text("$text▏", color = Color.White, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis)
        }
        LAYERS[layer].forEachIndexed { line, keys ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                keys.forEachIndexed { index, key ->
                    PadKey(key.toString(), "Tecla $key", first.takeIf { line == 0 && index == 0 }) { if (text.length < max) onText(text + key) }
                }
                repeat(10 - keys.length) { Box(Modifier.weight(1f)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PadKey(if (layer == 1) "abc" else "ABC", "Maiúsculas") { layer = if (layer == 1) 0 else 1 }
            PadKey(if (layer == 2) "abc" else "#+=", "Símbolos") { layer = if (layer == 2) 0 else 2 }
            PadKey("Espaço", "Espaço") { if (text.length < max) onText("$text ") }
            PadKey("Apagar", "Apagar") { onText(text.dropLast(1)) }
            PadKey(done, done, on = ready) { if (ready) onDone() }
        }
    }
}

@Composable
internal fun androidx.compose.foundation.layout.RowScope.PadKey(
    label: String, says: String, focus: FocusRequester? = null, on: Boolean = true, press: () -> Unit,
) = Box(
    Modifier.weight(1f).gamepadCard(press, focus).semantics { contentDescription = says }.height(40.dp),
    Alignment.Center,
) { Text(label, color = if (on) Color.White else Color(0xFF6F8496), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
