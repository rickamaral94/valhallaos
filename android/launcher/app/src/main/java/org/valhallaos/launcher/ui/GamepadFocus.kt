package org.valhallaos.launcher.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import org.valhallaos.launcher.ui.theme.ValhallaColors

/**
 * Gamepad-first focus helpers.
 *
 * D-pad / left-stick movement is handled by Compose's built-in focus search
 * (every card is [focusable]); this file adds what Compose does not do for a
 * console UI out of the box:
 * - a visible focus ring that never disappears (docs/frontend.md),
 * - A (BUTTON_A / DPAD_CENTER / ENTER) confirms, B (BUTTON_B / BACK) goes
 *   back, LB/RB switch the Jogos/Aplicativos sections.
 */

/** True for the "confirm" keys: gamepad A, D-pad centre, Enter. */
fun isConfirmKey(nativeKeyCode: Int): Boolean = nativeKeyCode in setOf(
    AndroidKeyEvent.KEYCODE_BUTTON_A,
    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
    AndroidKeyEvent.KEYCODE_ENTER,
    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
)

/** True for the "back" keys: gamepad B and system Back. */
fun isBackKey(nativeKeyCode: Int): Boolean = nativeKeyCode in setOf(
    AndroidKeyEvent.KEYCODE_BUTTON_B,
    AndroidKeyEvent.KEYCODE_BACK,
)

/**
 * Makes a card focusable with a white ring when focused, clickable by touch,
 * and confirmable with gamepad A. [focusRequester] lets the screen set the
 * initial focus so the ring is visible from the first frame.
 */
@Composable
fun Modifier.gamepadCard(
    onConfirm: () -> Unit,
    focusRequester: FocusRequester? = null,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    var modifier = this
        .border(
            width = if (focused) 3.dp else 1.dp,
            color = if (focused) ValhallaColors.FocusBorder else ValhallaColors.SurfaceVariant,
            shape = shape,
        )
        .onKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && isConfirmKey(event.key.nativeKeyCode)) {
                onConfirm()
                true
            } else {
                false
            }
        }
        .clickable(interactionSource = interactionSource, indication = null) { onConfirm() }
        .focusable(interactionSource = interactionSource)
    if (focusRequester != null) {
        modifier = modifier.focusRequester(focusRequester)
    }
    return modifier
}

/**
 * Section switching + back handling for a whole screen. Attach to the root
 * container; unhandled keys fall through to Compose focus search (D-pad).
 */
fun Modifier.gamepadSections(
    onPreviousSection: () -> Unit,
    onNextSection: () -> Unit,
    onBack: () -> Boolean,
): Modifier = this.onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
    when (event.key.nativeKeyCode) {
        AndroidKeyEvent.KEYCODE_BUTTON_L1 -> {
            onPreviousSection()
            true
        }
        AndroidKeyEvent.KEYCODE_BUTTON_R1 -> {
            onNextSection()
            true
        }
        else -> if (isBackKey(event.key.nativeKeyCode)) onBack() else false
    }
}

/** Keys the root handler treats as section/back input (for tests/docs). */
val SectionKeys: Set<Key> = setOf(Key.ButtonL1, Key.ButtonR1, Key.ButtonB, Key.Back)
