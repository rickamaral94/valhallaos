package org.valhallaos.launcher

import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.console.PowerMenu
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE

/** The menu of the power button; that Android really calls it only a device shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class PowerMenuTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java))

    @Before
    fun console() = shadowOf(app.packageManager).setSystemFeature(SUPERVISOR_FEATURE, true)

    private fun menu(vararg codes: Int) = Robolectric.buildActivity(PowerMenu::class.java).setup().get().also { menu ->
        for (code in codes) for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            menu.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
        }
    }

    @Test
    fun aRightAwayOnlyCloses() {
        assertTrue(menu(KeyEvent.KEYCODE_BUTTON_A).isFinishing)
        assertTrue(menu(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_B).isFinishing)
        assertEquals(0, power.timesRebooted)
    }

    @Test
    fun theLastOneRestarts() {
        menu(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(1, power.timesRebooted)
    }

    @Test
    fun outsideValhallaOsItDoesNotOpen() {
        shadowOf(app.packageManager).setSystemFeature(SUPERVISOR_FEATURE, false)
        assertTrue(menu().isFinishing)
        shadowOf(app.packageManager).setSystemFeature(SUPERVISOR_FEATURE, true)
        assertFalse(menu().isFinishing)
    }

    @Test
    fun itTakesTheButton() {
        PowerMenu.takeButton(app)
        assertEquals(5, Settings.Global.getInt(app.contentResolver, "power_button_long_press", -1))
        assertEquals("org.valhallaos.launcher/.console.PowerMenu", Settings.Secure.getString(app.contentResolver, "assistant"))
    }
}
