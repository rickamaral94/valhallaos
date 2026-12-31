package org.valhallaos.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.ui.theme.LocalAccent
import org.valhallaos.launcher.ui.theme.ValhallaColors

/** The launcher's own icons, lines on a 24 by 24 grid. */
enum class Glyph(internal val path: String, internal val filled: Boolean = false) {
    LOGO("M1 3 H8 L12.4 12.6 L10 18 Z M14 3 H23 L12.6 21 H11 L9.8 18.4 L16.4 7 Z", filled = true),
    HOME("M3 11 L12 3 L21 11 M5 9.5 V21 H19 V9.5 M10 21 V14 H14 V21"),
    BOOKS("M3 4 H8 V20 H3 Z M8 4 H13 V20 H8 Z M15 5 L18.5 4.2 L22 19 L18.5 20 Z"),
    APPS("M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z"),
    STAR("M12 3 L14.8 8.9 L21.2 9.7 L16.5 14.1 L17.7 20.5 L12 17.4 L6.3 20.5 L7.5 14.1 L2.8 9.7 L9.2 8.9 Z"),
    BOLT("M13 2 L5 14 H11 L10 22 L19 9 H13 Z"),
    SLIDERS("M4 7 H14 M18 7 H20 M4 17 H6 M10 17 H20 M18 7 A2 2 0 1 1 14 7 A2 2 0 1 1 18 7 M10 17 A2 2 0 1 1 6 17 A2 2 0 1 1 10 17"),
    SEARCH("M17 10.5 A6.5 6.5 0 1 1 4 10.5 A6.5 6.5 0 1 1 17 10.5 M15.3 15.3 L21 21"),
    BULB("M8.5 18 V15 A6.5 6.5 0 1 1 15.5 15 V18 Z M10 21 H14"),
    GAUGE("M4.5 18 A9 9 0 1 1 19.5 18 M12 14 L16 9"),
    PAD(
        "M7 7 H17 A5 5 0 0 1 22 12 L21 17 A2.5 2.5 0 0 1 16.5 17.5 L15 15.5 H9 L7.5 17.5 " +
            "A2.5 2.5 0 0 1 3 17 L2 12 A5 5 0 0 1 7 7 M8 9.5 V13 M6.2 11.2 H9.8 M16 11.2 H16.2",
    ),
    IMAGE("M3 5 H21 V19 H3 Z M3 16 L9 10 L14 15 L17 12 L21 16"),
    FOLDER("M3 5 H10 L12 8 H21 V19 H3 Z"),
    TV("M3 5 H21 V17 H3 Z M8 21 H16"),
    WIFI("M2.5 9 A14 14 0 0 1 21.5 9 M6 13 A9 9 0 0 1 18 13 M9.3 16.6 A4.2 4.2 0 0 1 14.7 16.6 M12 20 H12.1"),
    BLUETOOTH("M6.5 7.5 L17 16.5 L12 21 V3 L17 7.5 L6.5 16.5"),
    SOUND("M3 9.5 H7 L12 5 V19 L7 14.5 H3 Z M15.5 9 A4.5 4.5 0 0 1 15.5 15 M18 6.5 A8 8 0 0 1 18 17.5"),
    SUN("M16 12 A4 4 0 1 1 8 12 A4 4 0 1 1 16 12 M12 2.5 V5 M12 19 V21.5 M2.5 12 H5 M19 12 H21.5 M5.3 5.3 L7 7 M17 17 L18.7 18.7 M18.7 5.3 L17 7 M7 17 L5.3 18.7"),
    LOCK("M5 11 H19 V21 H5 Z M8 11 V8 A4 4 0 0 1 16 8 V11"),
    FAN("M14 12 A2 2 0 1 1 10 12 A2 2 0 1 1 14 12 M12 10 C10 6 12 3 15 4 C17 5 15 8 13.7 11 M14 12 C18 10 21 12 20 15 C19 17 16 15 13 13.7 M12 14 C14 18 12 21 9 20 C7 19 9 16 10.3 13 M10 12 C6 14 3 12 4 9 C5 7 8 9 11 10.3"),
}

@Composable
internal fun GlyphIcon(glyph: Glyph, size: Dp = 20.dp, color: Color = ValhallaColors.OnSurface, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).drawWithCache {
            val path = PathParser().parsePathString(glyph.path).toPath()
            val stroke = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val factor = this.size.width / 24f
            onDrawBehind {
                scale(factor, pivot = Offset.Zero) {
                    if (glyph.filled) drawPath(path, color) else drawPath(path, color, style = stroke)
                }
            }
        },
    )
}

/** Navy, lit from the top by the selected game; [hero] shows its landscape art. */
@Composable
internal fun Backdrop(item: LibraryItem?, hero: Boolean) {
    Crossfade(item to hero, animationSpec = tween(400), label = "backdrop") { (shown, wide) ->
        val art = shown?.let { rememberArtwork(it) }
        val panorama = rememberPanorama(shown?.panorama.takeIf { wide })
        Box(Modifier.fillMaxSize()) {
            if (panorama != null) {
                Image(panorama, null, Modifier.fillMaxWidth().height(286.dp), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxWidth().height(286.dp).background(HERO_LEFT))
                Box(Modifier.fillMaxWidth().height(287.dp).background(HERO_DOWN))
            } else {
                if (shown != null) {
                    ArtLight(shown, art, Modifier.fillMaxWidth().height(if (wide) 286.dp else 210.dp), alpha = .6f)
                } else {
                    Box(Modifier.fillMaxWidth().height(210.dp).background(TEAL_LIGHT))
                }
                Box(Modifier.fillMaxWidth().height(if (wide) 287.dp else 211.dp).background(LIGHT_FADE))
            }
        }
    }
}

private val HERO_LEFT = Brush.horizontalGradient(0f to SCRIM, .24f to SCRIM.copy(alpha = .85f), .6f to Color.Transparent)
private val HERO_DOWN = Brush.verticalGradient(0f to SCRIM.copy(alpha = .4f), .2f to Color.Transparent, .7f to Color.Transparent, 1f to SCRIM)
private val LIGHT_FADE = Brush.verticalGradient(0f to SCRIM.copy(alpha = .28f), .45f to SCRIM.copy(alpha = .72f), 1f to SCRIM)
private val TEAL_LIGHT = Brush.horizontalGradient(
    0f to Color(0xFF07364A), .3f to Color(0xFF0B6377), .55f to Color(0xFF13909B), .75f to Color(0xFF0B5E70), 1f to Color(0xFF062B3E),
)

@Composable
internal fun TopBar(mode: String?, hot: Boolean, onSearch: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().height(38.dp).padding(horizontal = PAGE_MARGIN),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(Glyph.LOGO, 25.dp, Color.White)
        Text("VALHALLA OS", Modifier.padding(start = 18.dp), color = ValhallaColors.OnSurface, fontSize = 12.sp, letterSpacing = 4.5.sp)
        Spacer(Modifier.weight(1f))
        if (mode != null) Text(mode, Modifier.padding(end = 16.dp), color = if (hot) ValhallaColors.Warning else ValhallaColors.Muted, fontSize = 13.sp)
        if (onSearch != null) GlyphIcon(Glyph.SEARCH, 17.dp, modifier = Modifier.tap("Buscar", onSearch))
        DeviceStatus()
    }
}

@Composable
internal fun Footer(
    confirm: String, options: String?, onMenu: () -> Unit, onPanel: () -> Unit, setup: Boolean = false,
    letters: Boolean = false, search: Boolean = true, back: Boolean = true, subjects: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().background(Color(0x73020810)).height(36.dp).padding(horizontal = PAGE_MARGIN),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!setup) Hint("≡", "Menu", Modifier.tap("Abrir menu", onMenu))
        Hint("R3", "Desempenho", Modifier.tap("Abrir desempenho", onPanel))
        Spacer(Modifier.weight(1f))
        if (letters) Hint("LT/RT", "Letra")
        if (subjects) Hint("LB/RB", "Assunto")
        if (search && !setup) Hint("Y", "Buscar")
        if (options != null) Hint("X", options)
        Hint("A", confirm)
        if (back) Hint("B", "Voltar")
    }
}

/** A controller button, drawn; not [lit]: it does nothing right now. */
@Composable
internal fun Key(name: String, lit: Boolean = true) {
    val round = name.length == 1 && name != "≡"
    Text(
        name,
        color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.alpha(if (lit) 1f else .3f)
            .border(1.2.dp, Color(0xE6FFFFFF), if (round) CircleShape else RoundedCornerShape(5.dp))
            .widthIn(min = if (round) 19.dp else 23.dp)
            .padding(horizontal = if (name.length > 1) 5.dp else 0.dp, vertical = if (round) 3.dp else 2.dp),
    )
}

@Composable
internal fun Hint(button: String, action: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Key(button)
        Text(action, color = ValhallaColors.OnSurface, fontSize = 13.sp)
    }
}

/** Tabs changed with LB and RB, or by touch; the D-pad never stops on them. */
@Composable
internal fun TabStrip(labels: List<String>, current: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Key("LB", lit = current > 0)
        labels.forEachIndexed { index, label ->
            val on = index == current
            Text(
                label, fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                color = if (on) Color.White else ValhallaColors.Muted,
                modifier = Modifier.tap(label) { onSelect(index) }.semantics { selected = on }.drawBehind {
                    if (on) drawRect(accent, Offset(-4.dp.toPx(), size.height - 3.dp.toPx()), Size(size.width + 8.dp.toPx(), 3.dp.toPx()))
                }.padding(top = 5.dp, bottom = 6.dp),
            )
        }
        Key("RB", lit = current < labels.lastIndex)
    }
}

@Composable
internal fun PageTitle(title: String, detail: String = "", modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        Text(
            detail, Modifier.weight(1f).padding(start = 24.dp), color = ValhallaColors.Muted, fontSize = 14.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
        )
    }
}

/** One line of a menu: what it is on the left, how it is on the right. */
@Composable
internal fun OptionRow(
    label: String,
    onClick: () -> Unit,
    value: String = "",
    detail: String? = null,
    glyph: Glyph? = null,
    chip: Color? = null,
    focus: FocusRequester? = null,
    opens: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().gamepadCard(onClick, focus).heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) { RowText(label, value, detail, glyph, chip, opens) }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.RowText(
    label: String, value: String, detail: String?, glyph: Glyph?, chip: Color?, opens: Boolean,
) {
    if (glyph != null) GlyphIcon(glyph, 20.dp)
    if (chip != null) Box(Modifier.size(5.dp, 24.dp).background(chip))
    Column(Modifier.weight(1f)) {
        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, color = Color(0xFFC9DAE8), fontSize = 12.sp, lineHeight = 15.sp)
    }
    if (value.isNotEmpty()) Text(value, Modifier.widthIn(max = 300.dp), color = Color(0xFFD5E4EF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (opens) Text("›", color = Color.White, fontSize = 20.sp, lineHeight = 20.sp)
}

/** One answer of a [Question]. */
class Choice(val label: String, val value: String = "", val detail: String? = null, val chip: Color? = null, val pick: () -> Unit)

/** Something to choose or confirm, on top of the page. [start]: the answer already marked; for a confirmation, the safe one. */
class Question(val title: String, val text: String? = null, val choices: List<Choice>, val start: Int = 0)

@Composable
internal fun QuestionBox(question: Question?, cursor: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    if (question == null) return
    Box(Modifier.fillMaxSize().background(Color(0xB3020811)).tap("Fechar", onClose), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(500.dp).background(Color(0xFF14293D)).tap(question.title) {}
                .semantics { paneTitle = question.title },
        ) {
            Box(Modifier.fillMaxWidth().height(2.dp).background(LocalAccent.current))
            Column(Modifier.padding(horizontal = 26.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(question.title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                question.text?.let { Text(it, color = Color(0xFFD5E4EF), fontSize = 14.sp, lineHeight = 20.sp) }
                val list = rememberLazyListState()
                LaunchedEffect(cursor) { list.animateScrollToItem((cursor - 1).coerceAtLeast(0)) }
                LazyColumn(Modifier.heightIn(max = 290.dp), state = list, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    itemsIndexed(question.choices) { index, choice ->
                        val on = index == cursor
                        Row(
                            Modifier.fillMaxWidth()
                                .background(if (on) ValhallaColors.PanelSelected else Color(0xFF1D364C), RoundedCornerShape(CORNER))
                                .tap(choice.label) { onPick(index) }
                                .semantics { selected = on }
                                .heightIn(min = 42.dp).padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) { RowText(choice.label, choice.value, choice.detail, null, choice.chip, false) }
                    }
                }
            }
        }
    }
}

/** Where the side menu goes. */
enum class MenuEntry(val label: String, val glyph: Glyph) {
    HOME("Início", Glyph.HOME), LIBRARY("Biblioteca", Glyph.BOOKS), APPS("Aplicativos", Glyph.APPS),
    FAVORITES("Favoritos", Glyph.STAR), POWER("Energia", Glyph.BOLT), SETTINGS("Configurações", Glyph.SLIDERS),
}

@Composable
internal fun SideMenu(open: Boolean, cursor: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(tween(160)), exit = fadeOut(tween(135))) {
            Box(Modifier.fillMaxSize().background(Color(0xA6020811)).tap("Fechar menu", onClose))
        }
        AnimatedVisibility(open, enter = slideInHorizontally(tween(200)) { -it }, exit = slideOutHorizontally(tween(160)) { -it }) {
            Column(Modifier.width(280.dp).fillMaxHeight().background(Color(0xFF0A1B2B)).semantics { paneTitle = "Menu" }) {
                Row(Modifier.padding(start = 22.dp, top = 9.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.LOGO, 25.dp, Color.White)
                    Text("VALHALLA OS", Modifier.padding(start = 18.dp), color = Color.White, fontSize = 12.sp, letterSpacing = 4.5.sp)
                }
                MenuEntry.entries.forEachIndexed { index, entry ->
                    val on = index == cursor
                    Row(
                        Modifier.fillMaxWidth().height(46.dp)
                            .background(if (on) ValhallaColors.PanelSelected else Color.Transparent)
                            .tap(entry.label) { onPick(index) }.semantics { selected = on }
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        GlyphIcon(entry.glyph, 24.dp, Color.White)
                        Text(entry.label, color = Color.White, fontSize = 18.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.padding(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Hint("B", "Voltar")
                    Hint("A", "Selecionar")
                }
            }
        }
    }
}

/** Small explanation under a title. */
@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, color: Color = ValhallaColors.Muted) =
    Text(text, modifier, color = color, fontSize = 13.sp, lineHeight = 18.sp)
