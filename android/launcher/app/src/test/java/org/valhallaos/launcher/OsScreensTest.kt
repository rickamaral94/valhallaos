package org.valhallaos.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import org.valhallaos.launcher.supervisor.valhallad
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The fan and the stick lights on Valhalla OS, by the controller's buttons.
 * A stand-in answers for valhallad, whose own tests are in supervisor/tests;
 * ValhallaOsTest joins the two, on Linux.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class OsScreensTest {
    @Volatile private var curve = ""
    @Volatile private var light = "1:33:2BE0D8:FF8800"
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())

    @get:Rule(order = 0)
    val system = object : ExternalResource() {
        private val original = valhallad
        override fun before() {
            shadowOf(InstrumentationRegistry.getInstrumentation().targetContext.packageManager)
                .setSystemFeature(SUPERVISOR_FEATURE, true)
            valhallad = ::answer
        }

        override fun after() {
            valhallad = original
        }
    }

    @get:Rule(order = 1)
    val device = FakeDevice()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun answer(line: String): String {
        asked += line
        if (line.startsWith("light")) {
            if ("set=" in line) light = line.substringAfter("set=")
            return """{"ok":true,"light":"$light"}"""
        }
        if (line.startsWith("fan")) curve = line.substringAfter("curve=").takeIf { it != "auto" }.orEmpty()
        return """{"ok":true,"global":"balanced","global_hz":60,"session":"","requested":"balanced",
            "effective":"balanced","refresh_hz":60,"verified":true,"limited":false,"note":"","cpu_now_mhz":900,
            "gpu_now_mhz":220,"sensor_ok":true,"cpu_mhz":2726,"gpu_mhz":550,"fan_level":3,"fan_curve":"$curve",
            "temp_c":52,"battery":80,"charging":false,"ultra":false}"""
    }

    private fun press(vararg codes: Int) = codes.forEach { code ->
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            rule.runOnUiThread {
                rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
            }
            rule.waitForIdle()
        }
    }

    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { it.config.toString() }
    private fun shows(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun settle(what: String, done: () -> Boolean) = try {
        rule.waitUntil(8_000) {
            shadowOf(android.os.Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
            rule.mainClock.advanceTimeBy(100)
            rule.waitForIdle()
            done()
        }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("$what; focus: ${focused()}; asked: ${asked.takeLast(4)}")
    }

    /** Presses [key] until the focus is on [text]. */
    private fun goTo(text: String, key: Int) {
        repeat(14) {
            if (text in focused()) return
            press(key)
        }
        throw AssertionError("never reached '$text'; focus: ${focused()}")
    }

    private fun frame(name: String) {
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap).apply { scale(1920f / view.width, 1f) })
            val file = File("build/gallery/$name.png")
            requireNotNull(file.parentFile).mkdirs()
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun fan() {
        settle("the library") { focused().isNotEmpty() }
        press(KeyEvent.KEYCODE_BUTTON_START)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) } // Energia, just above Configurações
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the power page") { shows("Ventoinha 3 de 8") }
        goTo("Curva própria", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the first curve") { curve == "40:20,50:30,60:50,70:75,80:100" }
        settle("its bars") { shows("A partir de 60 °C") }
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        goTo("A partir de 60", KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("one step up") { curve == "40:20,50:30,60:60,70:75,80:100" }
        frame("40-ventoinha-sistema")
        goTo("Curva própria", KeyEvent.KEYCODE_DPAD_UP)
        goTo("Automática", KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("back to automatic") { curve.isEmpty() && asked.last { it.startsWith("fan") } == "fan curve=auto" }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun lights() {
        settle("the game's colour") { light.startsWith("1:33:") && light != "1:33:2BE0D8:FF8800" }
        press(KeyEvent.KEYCODE_BUTTON_START)
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        repeat(8) { if (!shows("Luz dos analógicos")) press(KeyEvent.KEYCODE_BUTTON_R1) }
        settle("the lights page") { "Luz dos analógicos" in focused() }
        goTo("Brilho da luz", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("brighter") { light.startsWith("1:50:") && shows("50%") }
        assertTrue("AYN's menu does not exist here", !shows("menu da AYN"))
        frame("41-luzes-sistema")
        goTo("Cor escolhida no Odin", KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the person's colours") { light == "1:50:2BE0D8:FF8800" }
        goTo("Luz dos analógicos", KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("off") { light.startsWith("0:") }
        assertEquals("0:50:2BE0D8:FF8800", light)
    }
}
