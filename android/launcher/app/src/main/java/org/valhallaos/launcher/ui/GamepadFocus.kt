package org.valhallaos.launcher.ui

import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
    var onSearch: () -> Unit = {}

    /** Leaves touch mode, where nothing is selected; true if it was in it. */
    var onWake: () -> Boolean = { false }
    private var swallowed = false

    /** The Home button arrives as an Intent, not as a key. */
    var onHome: () -> Unit = {}

    /** Returns true when consumed; [dispatch] forwards a translated event. */
    fun route(event: KeyEvent, onBack: () -> Unit, dispatch: (KeyEvent) -> Boolean): Boolean {
        val firstDown = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            if (firstDown) onPanel()
            return true
        }
        if (panelOpen) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_BUTTON_B ||
                event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            }
            return event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN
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
}

/**
 * The selected look: the element grows a little, gains a white ring set apart
 * from it and, for pictures, a halo of their own colour. Nothing is drawn while unfocused.
 */
@Composable
fun Modifier.focusHighlight(
    focused: Boolean,
    radius: Dp,
    glow: Color? = null,
    grow: Float = 1.05f,
): Modifier {
    val amount by animateFloatAsState(if (focused) 1f else 0f, tween(140), label = "focus")
    return zIndex(if (focused) 1f else 0f)
        .graphicsLayer {
            val scale = 1f + (grow - 1f) * amount
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            val a = amount
            if (a > 0f && glow != null) {
                // Paint only the halo. Filling the entire tile repeatedly is
                // especially wasteful behind the opaque landscape card.
                val band = 3.dp.toPx()
                for (step in 0 until 6) {
                    val out = (step + 0.5f) * band
                    drawRoundRect(
                        glow.copy(alpha = (6 - step) * 0.055f * a),
                        topLeft = Offset(-out, -out),
                        size = Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = CornerRadius(radius.toPx() + out),
                        style = Stroke(band),
                    )
                }
            }
            drawContent()
            if (a > 0f) {
                val gap = 3.dp.toPx()
                drawRoundRect(
                    ValhallaColors.FocusBorder.copy(alpha = a),
                    topLeft = Offset(-gap, -gap),
                    size = Size(size.width + 2 * gap, size.height + 2 * gap),
                    cornerRadius = CornerRadius(radius.toPx() + gap),
                    style = Stroke(2.5.dp.toPx()),
                )
            }
        }
}

/**
 * One focus stop, confirmed by touch or A. [onLongPress] is the touch
 * counterpart of X. [focusRequester] must precede the clickable, the node that
 * takes the focus.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.padClickable(
    interactionSource: MutableInteractionSource,
    onConfirm: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
): Modifier = then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
    .combinedClickable(
        interactionSource = interactionSource,
        indication = null,
        onLongClick = onLongPress,
        onClick = onConfirm,
    )

/** A translucent panel that is a single focus stop. */
@Composable
fun Modifier.gamepadCard(
    onConfirm: () -> Unit,
    selected: Boolean = false,
    focusRequester: FocusRequester? = null,
    radius: Dp = 16.dp,
    grow: Float = 1.03f,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    return focusHighlight(focused, radius, grow = grow)
        .background(
            if (selected || focused) ValhallaColors.PanelSelected else ValhallaColors.Panel,
            RoundedCornerShape(radius),
        )
        .padClickable(interactionSource, onConfirm, focusRequester = focusRequester)
}

/** Pill that turns white under the focus, like the big-picture consoles. */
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
    val focused by interactionSource.collectIsFocusedAsState()
    val fill = when {
        play && focused -> ValhallaColors.PlayBright
        play -> ValhallaColors.PlayGreen
        focused -> Color.White
        selected -> ValhallaColors.PanelSelected
        else -> ValhallaColors.Panel
    }
    Box(
        modifier = modifier
            .focusHighlight(focused, 24.dp)
            .heightIn(min = if (compact) 36.dp else 44.dp)
            .background(fill, CircleShape)
            .padClickable(interactionSource, onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = if (compact) 14.dp else 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (focused) ValhallaColors.Background else ValhallaColors.OnSurface,
            fontSize = 14.sp,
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
