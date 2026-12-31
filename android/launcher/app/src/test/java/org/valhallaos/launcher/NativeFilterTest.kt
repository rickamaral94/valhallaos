package org.valhallaos.launcher

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.isNative
import org.valhallaos.launcher.model.LibraryItem

/** What runs by itself carries a mark, and the library separates it from what needs an emulator. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class NativeFilterTest {

    @get:Rule(order = 0)
    val device = FakeDevice()

    @get:Rule(order = 1)
    val roms = object : ExternalResource() {
        override fun before() = runBlocking {
            val library = Library(InstrumentationRegistry.getInstrumentation().targetContext)
            library.refreshApps()
            library.addFolder(FakeStorage.ROMS)
            library.rescan()
            Unit
        }
    }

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

    private fun shows(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun card(title: String) = rule.onAllNodes(hasContentDescription(title)).fetchSemanticsNodes().isNotEmpty()
    private fun marked() = rule.onAllNodes(hasStateDescription("Nativo")).fetchSemanticsNodes().size

    @Test
    fun theLibraryFiltersByMark() {
        settle { card("Ágil Corrida") }
        press(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Emulados") && card("Okami") && card("Ágil Corrida") }
        assertEquals("only the Android game is marked", 1, marked())
        assertTrue("the name of the focused one", shows("Ágil Corrida  ·  Nativos"))

        press(KeyEvent.KEYCODE_BUTTON_R1)
        settle { !card("Okami") }
        assertTrue(card("Ágil Corrida"))
        settle { shows("Ágil Corrida  ·  Nativos") } // the same card, in another tab, says its name again
        assertTrue(shows("Opções"))

        press(KeyEvent.KEYCODE_BUTTON_R1)
        settle { card("Okami") }
        assertFalse(card("Ágil Corrida"))
        assertEquals(0, marked())
    }

    @Test
    fun choosingThePageAlreadyShowingKeepsItsButtons() {
        settle { card("Ágil Corrida") }
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        settle { shows("Opções") }
        press(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_A) // Início, being there
        settle { !shows("Configurações") }
        assertTrue(shows("Opções"))
    }

    private fun focused() = rule.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { it.config.toString() }

    private fun down(to: String) {
        repeat(12) { if (to !in focused()) press(KeyEvent.KEYCODE_DPAD_DOWN) }
        assertTrue(focused(), to in focused())
    }

    @Test
    fun aGameKeptAsAFileLeavesTheLibraryAndComesBack() {
        settle { card("Ágil Corrida") }
        press(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        settle { card("Okami") }
        assertFalse("no empty tab", shows("Guardados"))
        repeat(8) { if ("Okami" !in focused()) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        press(KeyEvent.KEYCODE_BUTTON_X)
        settle { shows("Mais opções") }
        down("Mais opções")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Guardar só o arquivo") }
        down("Guardar só o arquivo")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Voltar para a biblioteca") }
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_B)
        settle { shows("Guardados") && !card("Okami") }

        // Another launch, and another reading of the folders: still out, still known.
        val again = Library(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking { again.refreshApps(); again.rescan() }
        assertEquals(listOf("Okami"), again.stored.map { it.title })
        assertFalse(again.games.any { it.title == "Okami" })
        assertTrue("the file is untouched", FakeStorage.files.any { "Okami" in it })

        repeat(5) { press(KeyEvent.KEYCODE_BUTTON_R1) } // from the first tab to the last
        settle { card("Okami") && !card("Ágil Corrida") }
        press(KeyEvent.KEYCODE_BUTTON_X)
        settle { shows("Mais opções") }
        down("Mais opções")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Voltar para a biblioteca") }
        down("Voltar para a biblioteca")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_B)
        repeat(5) { press(KeyEvent.KEYCODE_BUTTON_L1) }
        settle { card("Okami") && card("Ágil Corrida") && !shows("Guardados") }
    }

    @Test
    fun anEmulatorIsNeverNative() {
        fun app(name: String) = LibraryItem("app:$name", name, true, packageName = name)
        assertTrue(app("com.totkrecompandroid").isNative)
        assertTrue(app("com.gtavport.app").isNative)
        assertFalse(app("com.xiaoji.egggame").isNative)
        assertFalse(LibraryItem("r", "Okami", true, system = "ps2").isNative)
    }
}
