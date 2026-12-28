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
class LightsGalleryTest {
    /** The real Ponte, writing in the simulated Android's settings. */
    @get:Rule(order = -1)
    val ponte = object : org.junit.rules.ExternalResource() {
        override fun before() {
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            val info = android.content.pm.ProviderInfo().apply {
                authority = "org.valhallaos.ponte"
                packageName = ctx.packageName
                name = "org.valhallaos.ponte.Bridge"
                applicationInfo = ctx.applicationInfo
            }
            shadowOf(ctx.packageManager).addOrUpdateProvider(info)
            org.robolectric.Robolectric.buildContentProvider(org.valhallaos.ponte.Bridge::class.java).create(info)
            mapOf("performance_mode" to "0", "fan_mode" to "4", "peak_refresh_rate" to "60.0", ON to "1,1", COLORS to MINE)
                .forEach { (key, value) -> Settings.System.putString(ctx.contentResolver, key, value) }
        }
    }

    private fun colors() = Settings.System.getString(rule.activity.contentResolver, COLORS)

    /** Waits as the person would: the lights change a moment after the focus. */
    private fun lightsBecome(what: String, check: (String) -> Boolean) = try {
        rule.waitUntil(8_000) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(200, java.util.concurrent.TimeUnit.MILLISECONDS)
            rule.mainClock.advanceTimeBy(200)
            rule.waitForIdle()
            check(colors())
        }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("$what, but the lights are ${colors()}")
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
    fun lights() {
        addRoms()
        lightsBecome("the first game's colour") { it != MINE }
        val first = colors()
        frame("25-luz-jogo-1")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        lightsBecome("the next game's colour") { it != first }
        frame("26-luz-jogo-2")
        press(KeyEvent.KEYCODE_BUTTON_START)
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        while (!shows("Luz dos analógicos")) press(KeyEvent.KEYCODE_BUTTON_R1)
        assertFocused("Luz dos analógicos")
        frame("27-luzes")
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertFocused("Cor do modo de energia")
        press(KeyEvent.KEYCODE_BUTTON_A)
        lightsBecome("Balanceado's blue") { val c = android.graphics.Color.parseColor(it.substringBefore(',')); (c and 0xFF) == 0xFF && (c shr 16 and 0xFF) < 0x60 }
        frame("28-luzes-energia")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        lightsBecome("the person's own colours again") { it == MINE }
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_UP) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { Settings.System.getString(rule.activity.contentResolver, ON) == "0,0" }
        assertEquals(MINE, colors())
    }

    private companion object {
        const val ON = "joystick_light_enabled"
        const val COLORS = "joystick_led_light_picker_color"
        const val MINE = "#2BE0D8,#FF8800"
    }
}
