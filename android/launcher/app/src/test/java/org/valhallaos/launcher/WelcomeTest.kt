package org.valhallaos.launcher

import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.console.FirstRun
import org.valhallaos.launcher.console.Zone
import org.valhallaos.launcher.console.wearOurColors
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import java.util.TimeZone

/** A console that nobody has set up yet, with the controller alone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class WelcomeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val zone = TimeZone.getDefault()

    @get:Rule(order = 0)
    val fresh = object : ExternalResource() {
        override fun before() {
            shadowOf(context.packageManager).setSystemFeature(SUPERVISOR_FEATURE, true)
            Settings.Global.putInt(context.contentResolver, Settings.Global.DEVICE_PROVISIONED, 0)
            TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"))
        }

        override fun after() = TimeZone.setDefault(zone)
    }

    @get:Rule(order = 1)
    val device = FakeDevice()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun press(vararg codes: Int) = codes.forEach { code ->
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD)) }
            rule.waitForIdle()
        }
    }

    private fun shows(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { it.config.toString() }

    @Test
    fun theWelcomePageOpensOnceAndLeadsToTheLauncher() {
        assertTrue(shows("Bem-vindo ao Valhalla OS"))
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.DEVICE_PROVISIONED))
        assertEquals(1, Settings.Secure.getInt(context.contentResolver, "user_setup_complete"))
        assertTrue(focused(), "Conectar ao Wi-Fi" in focused())
        assertFalse("sem a loja não há conta para pedir", shows("Conta Google"))
        assertFalse(shows("Buscar") || shows("Menu"))
        // Nothing else opens from here.
        press(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_R1)
        assertTrue(shows("Bem-vindo ao Valhalla OS"))

        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("Manaus"))
        press(KeyEvent.KEYCODE_BUTTON_B) // closes the question, not the page
        assertFalse(shows("Manaus"))
        assertEquals("Brasília", Zone.now())

        assertTrue("fica até a pessoa sair", FirstRun(context).pending)
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertFalse(shows("Bem-vindo"))
        assertTrue(shows("Buscar"))
        assertTrue(FirstRun(context).let { it.begin(); !it.pending })
    }

    @Test
    fun wifiOpensInsideAndBReturns() {
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("B volta"))
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue(shows("Bem-vindo"))
    }

    @Test
    fun androidTakesOurColourAndKeepsWhatItAdds() {
        val resolver = context.contentResolver
        fun now() = Settings.Secure.getString(resolver, "theme_customization_overlay_packages")
        wearOurColors(resolver)
        assertEquals("FF0E7C86", org.json.JSONObject(now()).getString("android.theme.customization.system_palette"))
        val stamped = now().dropLast(1) + ",\"_applied_timestamp\":1}"
        Settings.Secure.putString(resolver, "theme_customization_overlay_packages", stamped)
        wearOurColors(resolver)
        assertEquals(stamped, now()) // written again, Android would repaint at every start
    }
}
