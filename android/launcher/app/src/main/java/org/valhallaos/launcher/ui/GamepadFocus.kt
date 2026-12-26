package org.valhallaos.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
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

    /** Returns true when consumed; [dispatch] forwards a translated event. */
    fun route(event: KeyEvent, onBack: () -> Unit, dispatch: (KeyEvent) -> Boolean): Boolean {
        val firstDown = event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_L1 -> if (firstDown) onPreviousSection()
            KeyEvent.KEYCODE_BUTTON_R1 -> if (firstDown) onNextSection()
            KeyEvent.KEYCODE_BUTTON_B ->
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            // Repeats are dropped: holding A to open a game's page must not
            // also press "Jogar" on that page.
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

/** White ring while [interactionSource] is focused, thin outline otherwise. */
@Composable
fun Modifier.focusRing(interactionSource: InteractionSource, shape: Shape): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    return border(
        width = if (focused) 3.dp else 1.dp,
        color = if (focused) ValhallaColors.FocusBorder else ValhallaColors.SurfaceVariant,
        shape = shape,
    )
}

/**
 * Makes a card a single focus stop with a ring, confirmed by touch or A.
 * [focusRequester] must precede [clickable], the node that takes the focus.
 */
@Composable
fun Modifier.gamepadCard(
    onConfirm: () -> Unit,
    focusRequester: FocusRequester? = null,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return focusRing(interactionSource, RoundedCornerShape(12.dp))
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .clickable(interactionSource = interactionSource, indication = null) { onConfirm() }
}
