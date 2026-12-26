package org.valhallaos.launcher

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Drives the real MainActivity with the key codes the Portal's built-in
 * controller sends, on a Portal-sized screen (1920x1080, 360 dpi).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class GamepadNavigationTest {

    @get:Rule(order = 0)
    val controllerMode = object : ExternalResource() {
        override fun before() = InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
    }

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    @Before
    fun firstScreenReady() = rule.waitForIdle()

    private fun send(action: Int, code: Int, repeat: Int = 0) {
        rule.runOnUiThread {
            rule.activity.dispatchKeyEvent(
                KeyEvent(0, 0, action, code, repeat, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD),
            )
        }
        rule.waitForIdle()
    }

    private fun press(vararg codes: Int) = codes.forEach {
        send(KeyEvent.ACTION_DOWN, it)
        send(KeyEvent.ACTION_UP, it)
    }

    private fun shows(text: String) =
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun assertFocused(text: String) {
        assertEquals("exactly one focused item", 1, rule.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        rule.onNode(isFocused()).assertIsDisplayed()
        rule.onAllNodes(hasClickAction() and hasText(text, substring = true)).onFirst().assertExists()
        val label = rule.onNode(isFocused()).fetchSemanticsNode().config.toString()
        assertTrue("focus on '$text' but was $label", label.contains(text))
    }

    @Test
    fun startsFocusedAndEveryPageKeepsFocus() {
        assertFocused("Abrir")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Jogar / Abrir")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Abrir")
        press(KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(shows("Aplicativos Android completos"))
        assertFocused("Balanceado")
        press(KeyEvent.KEYCODE_BUTTON_L1)
        assertFocused("Abrir")
    }

    @Test
    fun backReturnsToTheSameCard() {
        press(KeyEvent.KEYCODE_DPAD_DOWN) // the card centred under the hero
        assertFocused("Tears of the Kingdom")
        press(KeyEvent.KEYCODE_DPAD_RIGHT) // one press, one card
        assertFocused("Crônicas da Maré")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Crônicas da Maré")
    }

    @Test
    fun holdingAOnlyOpensThePage() {
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A)
        repeat(3) { send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, repeat = it + 1) }
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Jogar / Abrir")
        assertFalse(shows("não está instalado/launchable"))
    }

    @Test
    fun ultraIsReachableWithTheControllerOnly() {
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFocused("Ultra Performance")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Confirmo a GPU")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Aplicar Ultra Performance")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("Aceito pelo supervisor"))
    }

    @Test
    fun backOnHomeDoesNotCloseTheLauncher() {
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFalse(rule.activity.isFinishing)
        assertFocused("Abrir")
    }
}
