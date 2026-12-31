package org.valhallaos.launcher.ui

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import org.valhallaos.launcher.ui.theme.ValhallaColors

/**
 * Gamepad buttons for the whole launcher, handled at the Activity so they
 * work even while no card has focus (first frame, after touch).
 *
 * On LineageOS the Odin 2 Portal's built-in controller shows up as an Xbox 360
 * pad (045e:028e) with standard key codes, so nothing here is device-specific
 * and USB/Bluetooth pads behave the same. D-pad and left stick are left to
 * Android, which turns both into focus navigation.
 */
class GamepadRouter {
    var onPreviousSection: () -> Unit = {}
    var onNextSection: () -> Unit = {}
    var onOptions: () -> Unit = {}
    var panelOpen = false
    var onPanel: () -> Unit = {}

    /** A, with the performance panel open. */
    var onPanelConfirm: () -> Unit = {}
    var onSearch: () -> Unit = {}
    var onMenu: () -> Unit = {}

    /** LT (-1) and RT (1). */
    var onLetter: (Int) -> Unit = {}
    private val pulled = mutableSetOf<Pair<Int, Boolean>>()

    /** The side menu or a question is open: it takes every button, the page behind keeps its focus. */
    var modal: () -> Boolean = { false }
    var onModalMove: (Int) -> Unit = {}
    var onModalConfirm: () -> Unit = {}
    private var armed = false

    /** Leaves touch mode, where nothing is selected; true if it was in it. */
    var onWake: () -> Boolean = { false }
    private var swallowed = false

    /** The Home button arrives as an Intent, not as a key. */
    var onHome: () -> Unit = {}

    /** The triggers come as an axis, and from some pads as a button too: one pull counts once. */
    fun triggers(left: Float, right: Float) {
        pull(-1, false, left)
        pull(1, false, right)
    }

    private fun pull(side: Int, button: Boolean, amount: Float) {
        val source = side to button
        val before = pulled.any { it.first == side }
        if (amount > PULLED) pulled += source else if (amount < RELEASED) pulled -= source
        if (!before && source in pulled && !panelOpen && !modal()) onLetter(side)
    }

    /** Returns true when consumed; [dispatch] forwards a translated event. */
    fun route(event: KeyEvent, onBack: () -> Unit, dispatch: (KeyEvent) -> Boolean): Boolean {
        val firstDown = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            if (firstDown) onPanel()
            return true
        }
        if (!panelOpen && (event.keyCode == KeyEvent.KEYCODE_BUTTON_START || event.keyCode == KeyEvent.KEYCODE_MENU)) {
            if (firstDown) onMenu()
            return true
        }
        if (!panelOpen && modal()) return routeModal(event, firstDown, onBack)
        if (panelOpen) {
            if (firstDown && event.keyCode in CONFIRM) onPanelConfirm()
            if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_BUTTON_B ||
                event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            }
            return event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN
        }
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R2) {
            val side = if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2) -1 else 1
            pull(side, true, if (event.action == KeyEvent.ACTION_DOWN) 1f else 0f)
            return true
        }
        val a = event.keyCode == KeyEvent.KEYCODE_BUTTON_A
        if (firstDown && (a || event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1)) {
            // After touch, the first A only shows what is selected.
            swallowed = onWake() && a
        }
        if (a && swallowed) return true
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> if (firstDown) onPreviousSection()
            KeyEvent.KEYCODE_BUTTON_R1 -> if (firstDown) onNextSection()
            KeyEvent.KEYCODE_BUTTON_X -> if (firstDown) onOptions()
            KeyEvent.KEYCODE_BUTTON_Y -> if (firstDown) onSearch()
            KeyEvent.KEYCODE_BUTTON_B ->
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            // Repeats are dropped: holding A to open a page must not
            // also press the first button of that page.
            KeyEvent.KEYCODE_BUTTON_A -> if (event.repeatCount == 0) {
                return dispatch(
                    KeyEvent(
                        event.downTime, event.eventTime, event.action,
                        KeyEvent.KEYCODE_DPAD_CENTER, 0, event.metaState,
                        event.deviceId, event.scanCode, event.flags, event.source,
                    ),
                )
            }
            else -> return false
        }
        return true
    }

    private fun routeModal(event: KeyEvent, firstDown: Boolean, onBack: () -> Unit): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> return false
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT -> if (down) onModalMove(-1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) onModalMove(1)
            // Pressed and released in here: the A that opened it must not also answer it.
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (firstDown) {
                    armed = true
                } else if (event.action == KeyEvent.ACTION_UP && armed) {
                    armed = false
                    if (!event.isCanceled) onModalConfirm()
                }
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE ->
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                    armed = false
                    onBack()
                }
        }
        return true
    }
}

private const val PULLED = .6f
private const val RELEASED = .4f
private val CONFIRM = setOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER)

/** Corners are nearly square everywhere. */
internal val CORNER = 3.dp

/** The selected look: a plain white frame. Nothing is drawn while unfocused. */
@Composable
fun Modifier.focusHighlight(focused: Boolean, radius: Dp = CORNER): Modifier {
    val amount by animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "focus")
    return zIndex(if (focused) 1f else 0f).drawWithContent {
        drawContent()
        if (amount > 0f) {
            val gap = 1.5.dp.toPx()
            drawRoundRect(
                ValhallaColors.FocusBorder.copy(alpha = amount),
                topLeft = Offset(-gap, -gap),
                size = Size(size.width + 2 * gap, size.height + 2 * gap),
                cornerRadius = CornerRadius(radius.toPx() + gap),
                style = Stroke(2.dp.toPx()),
            )
        }
    }
}

/**
 * One focus stop, confirmed by touch or A. [onLongPress] is the touch
 * counterpart of X. [focusRequester] must precede the clickable, the node that
 * takes the focus. [onFocused] draws the frame: an InteractionSource loses the
 * focus given on the very first frame of a page.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.padClickable(
    interactionSource: MutableInteractionSource,
    onConfirm: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    onFocused: (Boolean) -> Unit,
): Modifier = onFocusChanged { onFocused(it.isFocused) }.then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
    .combinedClickable(
        interactionSource = interactionSource,
        indication = null,
        onLongClick = onLongPress,
        onClick = onConfirm,
    )

/** A flat panel that is a single focus stop; teal under the controller. */
@Composable
fun Modifier.gamepadCard(
    onConfirm: () -> Unit,
    focusRequester: FocusRequester? = null,
    selected: Boolean = false,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val fill = if (selected || focused) ValhallaColors.PanelSelected else ValhallaColors.Panel
    return focusHighlight(focused)
        .background(fill, RoundedCornerShape(CORNER))
        .padClickable(interactionSource, onConfirm, focusRequester = focusRequester) { focused = it }
        .semantics { role = Role.Button }
}

@Composable
fun PadButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    play: Boolean = false,
    selected: Boolean = false,
    compact: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    val fill = when {
        play -> ValhallaColors.PlayGreen
        focused || selected -> ValhallaColors.PanelSelected
        else -> ValhallaColors.Panel
    }
    Box(
        modifier = modifier
            .focusHighlight(focused)
            .heightIn(min = if (compact) 34.dp else 43.dp)
            .background(fill, RoundedCornerShape(CORNER))
            .padClickable(interactionSource, onClick) { focused = it }
            .semantics { role = Role.Button }
            .padding(horizontal = if (compact) 14.dp else 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = if (play) 17.sp else 14.sp,
            fontWeight = if (play || selected || focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Keeps the focused item, its ring and its caption clear of the edges. */
@OptIn(ExperimentalFoundationApi::class)
class RoomyScroll(private val marginPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val margin = marginPx.coerceAtMost(((containerSize - size) / 2).coerceAtLeast(0f))
        return when {
            offset < margin -> offset - margin
            offset + size > containerSize - margin -> offset + size - (containerSize - margin)
            else -> 0f
        }
    }
}
