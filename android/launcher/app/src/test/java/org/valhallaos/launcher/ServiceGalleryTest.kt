package org.valhallaos.launcher

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drives the real MainActivity with the key codes the Portal's built-in
 * controller sends, on a Portal-sized screen (1920x1080, 360 dpi).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class ServiceGalleryTest {
    @Volatile private var samples = 0

    @get:Rule(order = -1)
    val telemetry = object : org.junit.rules.ExternalResource() {
        private val original = org.valhallaos.launcher.supervisor.valhallad
        override fun before() {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            (shadowOf(ctx.packageManager) as org.robolectric.shadows.ShadowPackageManager)
                .setSystemFeature(org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE, true)
            var index = 0
            val cpu = listOf(900, 1300, 1350, 1120, 980, 1770, 1920, 1100, 1350, 1800, 1390, 1140)
            val gpu = listOf(340, 320, 290, 340, 395, 267, 310, 340, 290, 248, 301, 375)
            org.valhallaos.launcher.supervisor.valhallad = { line ->
                if (line == "status") { index++; samples++ }
                """{"ok":true,"global":"balanced","global_hz":60,"session":"","effective":"balanced",
                "refresh_hz":60,"verified":true,"limited":false,"note":"","cpu_mhz":2726,"gpu_mhz":550,
                "temp_c":48,"fan_level":3,"battery":76,"ultra":true,"cpu_now_mhz":${cpu[index % cpu.size]},"gpu_now_mhz":${gpu[index % gpu.size]}}"""
            }
            val info = android.app.ActivityManager.MemoryInfo().apply {
                totalMem = 12L shl 30
                availMem = 7100L shl 20
            }
            shadowOf(ctx.getSystemService(android.app.ActivityManager::class.java)).setMemoryInfo(info)
            ctx.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level",76)
                .putExtra("scale",100).putExtra("temperature",330))
        }
        override fun after() {
            org.valhallaos.launcher.supervisor.valhallad = original
        }
    }


    @get:Rule(order = 0)
    val device = FakeDevice(withGames = false)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    /** Waits for the library's background work as well as for Compose. */
    private fun settle(done: () -> Boolean) = rule.waitUntil(5_000) {
        rule.waitForIdle()
        done()
    }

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

    private fun focusedText(): String =
        rule.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { it.config.toString() }

    private fun assertFocused(text: String) {
        try {
            settle { focusedText().contains(text) }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("focus should be on '$text' but is on: ${focusedText()}")
        }
        assertEquals("exactly one focused item", 1, rule.onAllNodes(isFocused()).fetchSemanticsNodes().size)
        rule.onNode(isFocused()).assertIsDisplayed()
    }

    /** From an empty library to six games, using the real folder picker flow. */
    private fun addRoms() {
        assertFocused("Adicionar jogos")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Adicionar pasta")
        press(KeyEvent.KEYCODE_BUTTON_A)
        val picker = shadowOf(rule.activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, picker.intent.action)
        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(FakeStorage.ROMS))
        }
        settle { shows("6 jogos de console") }
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
    }

    private fun startedPackage() = shadowOf(rule.activity).nextStartedActivity?.component?.packageName

    private fun home(fromGame: Boolean) {
        if (fromGame) rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.runOnUiThread {
            shadowOf(rule.activity) // same instance: singleTask
            InstrumentationRegistry.getInstrumentation()
                .callActivityOnNewIntent(rule.activity, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        }
        if (fromGame) rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitForIdle()
    }

    private fun startOkami() {
        addRoms()
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFocused("Okami")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("xyz.aethersx2.android", startedPackage())
    }

    private fun frame(name: String) {
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
            rule.runOnUiThread {
                val view = rule.activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                assertTrue(view.width in 1919..1920 && view.height == 1080)
                canvas.scale(1920f / view.width, 1f)
                view.draw(canvas)
                val file = java.io.File("build/gallery/$name.png")
                requireNotNull(file.parentFile).mkdirs()
                file.outputStream().use {
                    assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
        }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun servicePanel() {
        addRoms()
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_BUTTON_THUMBR)
        settle { shows(" / 2726 MHz") && shows(" / 550 MHz") }
        // Lifecycle delays can run on the main looper rather than the Compose clock.
        repeat(24) {
            val previous = samples
            rule.waitUntil(5_000) {
                shadowOf(android.os.Looper.getMainLooper()).idleFor(2100, java.util.concurrent.TimeUnit.MILLISECONDS)
                rule.mainClock.advanceTimeBy(2100)
                rule.waitForIdle()
                samples > previous
            }
        }
        assertTrue(samples >= 24)
        // Nobody touched it for longer than 30 s: it is dark, and one press only lights it.
        val care = org.valhallaos.launcher.ui.ScreenCare.of(rule.activity)
        assertTrue(care.dark)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertTrue("the panel stays open", !care.dark && shows(" / 2726 MHz"))
        frame("19-painel-servico")
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_START)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Balanceado")
        frame("24-energia-servico")
    }
}
