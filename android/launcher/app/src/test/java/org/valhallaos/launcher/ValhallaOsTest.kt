package org.valhallaos.launcher

import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.valhallaos.launcher.supervisor.RefreshRate

/** From a button press on the controller to the value in the kernel node. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class ValhallaOsTest {

    @get:Rule(order = 0)
    val portal = FakePortal()

    @get:Rule(order = 1)
    val device = FakeDevice()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun settle(done: () -> Boolean) = rule.waitUntil(8_000) {
        rule.waitForIdle()
        done()
    }

    private fun press(vararg codes: Int) = codes.forEach { code ->
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            rule.runOnUiThread {
                rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
            }
            rule.waitForIdle()
        }
    }

    private fun shows(text: String) =
        rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun focusOn(text: String) = settle {
        rule.onAllNodes(isFocused()).fetchSemanticsNodes().any { it.config.toString().contains(text) }
    }

    private fun started() = shadowOf(rule.activity).nextStartedActivity?.component?.packageName

    /** The game's options, Ultra confirmed and saved, back on the card. */
    private fun saveUltra() {
        focusOn("Ágil Corrida")
        press(KeyEvent.KEYCODE_BUTTON_X)
        focusOn("Jogar")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        focusOn("Ultra Performance")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        focusOn("Confirmo a GPU")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Salvo: Ultra Performance") }
        press(KeyEvent.KEYCODE_BUTTON_B)
        focusOn("Ágil Corrida")
    }

    private fun comeBack() {
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    }

    @Test
    fun choosingAModeChangesTheMachine() {
        settle { portal.gpuMhz == "550" && portal.cpuKhz == "2726400" } // Balanced since boot
        press(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R1)
        focusOn("✓ Balanceado")
        settle { shows("GPU até 550 MHz") && shows("✓ Confirmado pelo sistema") }
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Performance · 60 Hz ativado") && shows("GPU até 680 MHz") }
        assertEquals("680", portal.gpuMhz)
        assertEquals("3187200", portal.cpuKhz)
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Econômico · 60 Hz ativado") }
        assertEquals("401", portal.gpuMhz)
        assertEquals("1977600", portal.cpuKhz)
    }

    @Test
    fun aGameRunsInItsModeAndTheConsoleModeReturns() {
        saveUltra()
        assertEquals("550", portal.gpuMhz) // saving is not playing
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { portal.gpuMhz == "719" }
        settle { started() == "com.exemplo.corrida" }
        val settings = rule.activity.contentResolver
        assertEquals(60f, Settings.System.getFloat(settings, "min_refresh_rate"))
        comeBack()
        settle { portal.gpuMhz == "550" }
        settle { Settings.System.getFloat(settings, "min_refresh_rate") == 0f }
        // The choice is still there the next time.
        focusOn("Ágil Corrida")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { portal.gpuMhz == "719" }
    }

    @Test
    fun everyOptionOfAnAndroidGameIsReachable() {
        focusOn("Ágil Corrida")
        press(KeyEvent.KEYCODE_BUTTON_X)
        focusOn("Jogar")
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        focusOn("Mover para Apps")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        focusOn("Desinstalar")
        press(KeyEvent.KEYCODE_BUTTON_A)
        val page = shadowOf(rule.activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, page.action)
        assertEquals("package:com.exemplo.corrida", page.dataString)
    }

    @Test
    fun aRefusedUltraOpensTheGameAndSaysWhy() {
        saveUltra()
        portal.battery(25)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { started() == "com.exemplo.corrida" }
        assertEquals("680", portal.gpuMhz)
        val told = ShadowToast.getTextOfLatestToast()
        assertTrue(told, told.contains("Abrindo em Performance") && told.contains("bateria 25%"))
    }

    @Test
    fun aDeadServiceIsNeverShownAsSuccess() {
        saveUltra()
        portal.stopDaemon()
        press(KeyEvent.KEYCODE_BUTTON_A) // the game still opens
        settle { started() == "com.exemplo.corrida" }
        assertTrue(ShadowToast.getTextOfLatestToast().contains("não respondeu"))
        press(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R1)
        settle { shows("O serviço de energia não respondeu") }
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Não aplicado") }
        assertFalse(shows("ativado") || shows("Confirmado pelo sistema"))
    }

    @Test
    fun screenRateUsesAndroidsOwnSettings() {
        settle { shows("Balanceado · 60 Hz") } // the launcher has set its own rate by now
        val resolver = rule.activity.contentResolver
        fun value(key: String) = Settings.System.getFloat(resolver, key)
        val screen = RefreshRate(resolver)
        assertTrue(screen.apply(120, locked = true))
        assertEquals(120f to 120f, value("peak_refresh_rate") to value("min_refresh_rate"))
        assertTrue(screen.apply(90, locked = false))
        assertEquals(90f to 0f, value("peak_refresh_rate") to value("min_refresh_rate"))
    }
}
