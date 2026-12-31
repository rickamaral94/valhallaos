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
import org.valhallaos.launcher.ui.SettingsTab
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
            lineage.clear()
            val info = android.content.pm.ProviderInfo().apply { authority = "lineagesettings" }
            org.robolectric.Robolectric.buildContentProvider(LineageSettings::class.java).create(info)
        }

        override fun after() {
            valhallad = original
        }
    }

    @get:Rule(order = 1)
    val device = FakeDevice()

    @get:Rule(order = 2)
    val rule = createAndroidComposeRule<MainActivity>()

    private var ultra = false

    /** LineageOS's settings, which refuse what its own check refuses (Odin, 31/12/2026). */
    class LineageSettings : android.content.ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: android.net.Uri, columns: Array<String>?, where: String?, args: Array<String>?, sort: String?) =
            android.database.MatrixCursor(columns).apply {
                lineage.filterKeys { args == null || it in args }.forEach { (name, value) -> addRow(arrayOf(name, value)) }
            }
        override fun insert(uri: android.net.Uri, values: android.content.ContentValues?): android.net.Uri {
            val name = values!!.getAsString("name")
            val value = values.getAsString("value")
            require(name != "display_picture_adjustment" || value.split(',').all { it.split(':').size == 2 })
            lineage[name] = value
            return uri
        }
        override fun getType(uri: android.net.Uri): String? = null
        override fun delete(uri: android.net.Uri, where: String?, args: Array<String>?) = 0
        override fun update(uri: android.net.Uri, values: android.content.ContentValues?, where: String?, args: Array<String>?) = 0
    }

    private companion object {
        val lineage = mutableMapOf<String, String>()
    }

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
            "temp_c":52,"battery":80,"charging":false,"ultra":$ultra}"""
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

    /** What the person sees of the GPU's 692 MHz, with and without that table in the kernel. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun ultra() {
        settle("the library") { focused().isNotEmpty() }
        press(KeyEvent.KEYCODE_BUTTON_START)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the power page") { shows("Não instalado") }
        assertTrue(!shows("692 MHz"))
        ultra = true
        press(KeyEvent.KEYCODE_BUTTON_B)
        press(KeyEvent.KEYCODE_BUTTON_START)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the overclock") { shows("GPU até 692 MHz") }
        goTo("Ultra Performance", KeyEvent.KEYCODE_DPAD_DOWN)
        frame("41-ultra-692")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("how to use it") { shows("aperte X sobre o jogo") }
        assertTrue(asked.none { "ultra" in it })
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

    private fun openSettings(tab: String) {
        settle("the library") { focused().isNotEmpty() }
        press(KeyEvent.KEYCODE_BUTTON_START)
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        repeat(13) { if (tab !in focused()) press(KeyEvent.KEYCODE_BUTTON_R1) }
        settle("the page of $tab") { tab in focused() }
    }

    private fun air(name: String, dbm: Int, protection: String) = android.net.wifi.ScanResult().apply {
        SSID = name
        BSSID = "02:00:00:00:00:%02x".format(-dbm)
        level = dbm
        capabilities = protection
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun wifi() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = app.getSystemService(android.net.wifi.WifiManager::class.java)
        shadowOf(manager).setScanResults(
            listOf(
                air("Casa", -48, "[WPA2-PSK-CCMP][ESS]"), air("Casa", -70, "[WPA2-PSK-CCMP][ESS]"),
                air("Praça", -60, "[ESS]"), air("Trabalho", -65, "[WPA2-EAP-CCMP][ESS]"), air("", -40, "[ESS]"),
            ),
        )
        openSettings("Text : [Wi-Fi")
        settle("the networks") { shows("Casa") && shows("Praça") && shows("Trabalho") }
        assertEquals("one line per name", 1, rule.onAllNodes(hasText("Casa")).fetchSemanticsNodes().size)
        frame("42-wifi")
        goTo("Trabalho", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("why it cannot") { shows("Esta rede pede usuário") }
        press(KeyEvent.KEYCODE_BUTTON_B)
        goTo("Casa", KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the keyboard") { "Tecla 1" in focused() }
        repeat(7) { press(KeyEvent.KEYCODE_BUTTON_A) }
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        settle("what was typed") { shows("1111111q") }
        frame("43-teclado")
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle("B only leaves the keyboard") { shows("Casa") && !shows("Senha de") }
        assertTrue(manager.configuredNetworks.isEmpty())
        goTo("Casa", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the keyboard again") { "Tecla 1" in focused() }
        repeat(8) { press(KeyEvent.KEYCODE_BUTTON_A) }
        goTo("Maiúsculas", KeyEvent.KEYCODE_DPAD_DOWN)
        goTo("Conectar", KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle("the network saved") { manager.configuredNetworks.singleOrNull()?.SSID == "\"Casa\"" }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun soundAndScreen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = app.getSystemService(android.media.AudioManager::class.java)
        audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0)
        openSettings("Jogos e vídeos")
        val before = audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(before + 1, audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
        press(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(before - 1, audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
        frame("44-som")
        press(KeyEvent.KEYCODE_BUTTON_R1)
        settle("the screen page") { "Brilho" in focused() }
        fun setting(name: String) = android.provider.Settings.System.getInt(app.contentResolver, name, -1)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(140, setting("screen_brightness")) // 50% to 55%
        goTo("Cores", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("0:0.0|0.12|0.0|0.0|0.0", lineage["display_picture_adjustment"])
        settle("the new colours") { shows("Mais vivas") }
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("0:0.0|0.0|0.0|0.0|0.0", lineage["display_picture_adjustment"])
        goTo("Tom", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("1.0 0.96 0.88", lineage["display_color_adjustment"])
        goTo("Apagar a tela sem uso", KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(120_000, setting("screen_off_timeout"))
        frame("45-tela")
        press(KeyEvent.KEYCODE_BUTTON_R1)
        goTo("Desligar ou reiniciar", KeyEvent.KEYCODE_BUTTON_R1)
        val hidden = SettingsTab.entries.filterNot { tab ->
            rule.onAllNodes(hasText(tab.label)).fetchSemanticsNodes().any { it.boundsInRoot.height >= it.size.height - 1 }
        }
        assertEquals("every subject on one screen", emptyList<SettingsTab>(), hidden)
        frame("46-sistema")
        assertTrue(shows("Ajustes avançados"))
        assertTrue("those have pages of their own now", !shows("Todos os ajustes do Android"))
    }
}
