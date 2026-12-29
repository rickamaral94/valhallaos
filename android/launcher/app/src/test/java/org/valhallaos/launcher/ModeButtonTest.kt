package org.valhallaos.launcher

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import org.valhallaos.launcher.supervisor.valhallad
import org.valhallaos.launcher.ui.after
import java.util.concurrent.CopyOnWriteArrayList

/** R3 opens the performance panel, and there A goes through the modes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class ModeButtonTest {
    private val asked = CopyOnWriteArrayList<String>()

    @get:Rule(order = -1)
    val daemon = object : ExternalResource() {
        private val original = valhallad
        private var mode = "balanced"
        override fun before() {
            val packages = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
            shadowOf(packages).setSystemFeature(SUPERVISOR_FEATURE, true)
            valhallad = { line ->
                if (line.startsWith("global ")) {
                    asked += line
                    mode = PowerProfile.entries.first { it.id in line }.id
                }
                """{"ok":true,"global":"$mode","global_hz":60,"session":"","effective":"$mode","refresh_hz":60,"verified":true,
                "limited":false,"note":"","cpu_mhz":2726,"gpu_mhz":550,"temp_c":48,"fan_level":3,"battery":76,"ultra":true}"""
            }
        }
        override fun after() {
            valhallad = original
        }
    }

    @get:Rule(order = 0)
    val device = FakeDevice()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun settle(done: () -> Boolean) = rule.waitUntil(8_000) {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        done()
    }

    private fun press(code: Int) = rule.runOnUiThread {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
        }
    }

    private fun shows(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun oneButtonGoesThroughTheModesAndAsksOnlyForTheLast() {
        press(KeyEvent.KEYCODE_BUTTON_THUMBR)
        settle { shows("Aperte A para trocar") }
        press(KeyEvent.KEYCODE_BUTTON_A)
        press(KeyEvent.KEYCODE_BUTTON_A) // balanced, performance, eco: Ultra is not for the whole console here
        settle { asked.isNotEmpty() && shows("Aperte A para trocar") }
        assertEquals(1, asked.size)
        assertTrue(asked.single(), "eco" in asked.single())
        assertNull("no game opened behind it", shadowOf(rule.activity).nextStartedActivity)

        rule.onNodeWithContentDescription("Trocar o modo", substring = true).performClick()
        settle { asked.size == 2 }
        assertTrue(asked.last(), "balanced" in asked.last())
    }

    @Test
    fun theOrderIsTheOneAskedFor() {
        val all = PowerProfile.entries.toList()
        assertEquals(
            listOf(PowerProfile.BALANCED, PowerProfile.PERFORMANCE, PowerProfile.ULTRA, PowerProfile.ECO), all.map { all.after(it) },
        )
    }
}
