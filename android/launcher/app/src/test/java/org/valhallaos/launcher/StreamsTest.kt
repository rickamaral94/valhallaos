package org.valhallaos.launcher

import android.content.Intent
import android.net.wifi.WifiManager
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.data.HeavyGames
import org.valhallaos.launcher.data.InstalledAppsRepository
import org.valhallaos.launcher.data.Streams
import org.valhallaos.launcher.game.GameSessionService
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import org.valhallaos.launcher.supervisor.valhallad
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class StreamsTest {
    private val asked = CopyOnWriteArrayList<String>()

    @get:Rule(order = -1)
    val daemon = object : ExternalResource() {
        private val original = valhallad
        override fun before() {
            shadowOf(InstrumentationRegistry.getInstrumentation().targetContext.packageManager).setSystemFeature(SUPERVISOR_FEATURE, true)
            valhallad = { line ->
                asked += line
                """{"ok":true,"global":"eco","global_hz":60,"session":"","effective":"balanced","refresh_hz":120,"verified":true,
                "limited":false,"note":"","cpu_mhz":2726,"gpu_mhz":550,"temp_c":48,"fan_level":3,"battery":76,"ultra":true}"""
            }
        }
        override fun after() {
            valhallad = original
        }
    }

    @get:Rule(order = 0)
    val device = FakeDevice(stream = true)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun settle(done: () -> Boolean) = rule.waitUntil(8_000) {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
        done()
    }

    private fun shows(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aStreamOpensBalancedAt120HzWithItsSession() {
        repeat(4) {
            if (!shows("PXPlay")) {
                rule.runOnUiThread {
                    for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) rule.activity.dispatchKeyEvent(
                        KeyEvent(0, 0, action, KeyEvent.KEYCODE_BUTTON_R1, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD),
                    )
                }
                rule.waitForIdle()
            }
        }
        rule.onAllNodesWithText("PXPlay").onFirst().performClick()
        val app = shadowOf(rule.activity)
        var session: Intent? = null
        settle {
            generateSequence { app.nextStartedService }.forEach { if (it.component?.className == GameSessionService::class.java.name) session = it }
            session != null && asked.any { "psplay" in it }
        }
        assertTrue(session!!.getBooleanExtra("stream", false))
        assertTrue("sound without the equalizer", session!!.getBooleanExtra("direct", false))
        val line = asked.first { "psplay" in it }
        assertTrue(line, "balanced" in line && "120" in line)
    }

    @Test
    fun onlyAStreamKeepsWifiAwake() {
        val field = GameSessionService::class.java.getDeclaredField("wifi").apply { isAccessible = true }
        for (stream in listOf(true, false)) {
            // Through the real start: it also clears what another test left behind.
            GameSessionService.start(rule.activity, "app:x", "X", GameTuning(), false, direct = true, cpu = CpuPlan.NORMAL, stream = stream)
            val asked = generateSequence { shadowOf(rule.activity).nextStartedService }.last { it.hasExtra("stream") }
            val service = Robolectric.buildService(GameSessionService::class.java, asked).create().startCommand(0, 1)
            val lock = field.get(service.get()) as WifiManager.WifiLock?
            assertEquals(stream, lock?.isHeld == true)
            service.destroy()
            assertFalse("let go of at the end", lock?.isHeld == true)
        }
    }

    @Test
    fun warnsOnlyOfWifiThatHurts() {
        assertTrue(Streams.warningFor(2437, 54, -44)!!.contains("2,4 GHz, a 54 Mbps"))
        assertTrue(Streams.warningFor(5180, 400, -78)!!.contains("fraco"))
        assertNull(Streams.warningFor(5180, 866, -50))
        assertNull(Streams.warningFor(6115, 1200, -50))
        assertNull("not connected", Streams.warningFor(-1, -1, -127))
    }

    @Test
    fun streamsAreNeitherHeavyNorNative() = Streams.PACKAGES.forEach {
        val item = LibraryItem("app:$it", it, false, packageName = it)
        assertTrue(Streams.isStream(item) && it in InstalledAppsRepository.PLAYERS)
        assertFalse(HeavyGames.isHeavy(item))
    }
}
