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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onNodeWithContentDescription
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
class GalleryTest {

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

    /** Start, then down to the entry: the side menu always opens on the current page. */
    private fun menu(from: Int, to: Int) {
        press(KeyEvent.KEYCODE_BUTTON_START)
        settle { shows("Configurações") }
        repeat(kotlin.math.abs(to - from)) { press(if (to > from) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP) }
        press(KeyEvent.KEYCODE_BUTTON_A)
    }

    /** By the letters on the screen; their row ends at the first result. */
    private fun search(text: String, finds: String) {
        assertFocused("Tecla a")
        text.forEach { rule.onNodeWithContentDescription("Tecla $it").performSemanticsAction(SemanticsActions.OnClick) }
        settle { shows(finds) }
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFocused(finds)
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
    fun sections() {
        addRoms()
        menu(0, 1)
        assertFocused("Chrono Trigger")
        frame("20-biblioteca")
        press(KeyEvent.KEYCODE_BUTTON_L1)
        settle { shows("5 jogos") || shows("1 jogo") }
        frame("21-plataformas")
        press(KeyEvent.KEYCODE_BUTTON_START)
        frame("22-menu")
        press(KeyEvent.KEYCODE_BUTTON_B)
        menu(1, 2)
        assertFocused("Configurações")
        frame("09-aplicativos")
        press(KeyEvent.KEYCODE_BUTTON_X)
        frame("10-opcoes-app")
        press(KeyEvent.KEYCODE_BUTTON_B)
        menu(2, 4)
        assertFocused("Abrir ajustes do aparelho")
        frame("11-energia")
        menu(4, 5)
        assertFocused("Adicionar pasta")
        frame("12-ajustes")
        press(KeyEvent.KEYCODE_BUTTON_R1)
        assertFocused("Capas automáticas")
        frame("13-capas")
        press(KeyEvent.KEYCODE_BUTTON_R1)
        frame("14-emuladores")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun game() {
        assertFocused("Adicionar jogos")
        frame("01-inicio")
        addRoms()
        frame("02-biblioteca")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        frame("23-inicio-plataformas")
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertFocused("Chrono Trigger")
        press(KeyEvent.KEYCODE_BUTTON_THUMBR)
        settle { shows("RAM em uso") }
        frame("18-painel")
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle { !shows("RAM em uso") }
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertFocused("Jogar")
        frame("04-opcoes")
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("★ Favorito")
        frame("05-favorito")
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_Y)
        search("shadow", "Shadow of the Colossus")
        frame("03-busca")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun ultra() {
        addRoms()
        press(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Desempenho")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Modo de energia")
        frame("24-jogo-desempenho")
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Mapear toques")
        frame("25-jogo-controles")
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Trocar capa")
        frame("26-jogo-mais")
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Modo de energia")
        press(KeyEvent.KEYCODE_BUTTON_A)
        frame("06-perfis")
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Ultra Performance") }
        frame("07-ultra")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun back() {
        startOkami()
        home(fromGame = true)
        assertFocused("Voltar ao jogo")
        frame("08-retomar")
        press(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFocused("Começar de novo")
        press(KeyEvent.KEYCODE_BUTTON_A)
        frame("15-reiniciar")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun missing() {
        addRoms()
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("Falta um emulador de Nintendo Switch"))
        frame("16-emulador-ausente")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun closed() {
        startOkami()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle { shows("Jogos recentes") }
        home(fromGame = false)
        frame("17-continuar")
    }
}
