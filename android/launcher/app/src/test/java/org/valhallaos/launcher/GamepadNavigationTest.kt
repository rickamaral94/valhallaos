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
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.onRoot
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
class GamepadNavigationTest {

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

    @Test
    fun drawerDoesNotLaunchOrMoveBehindIt() {
        addRoms()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFocused("Hades")
        press(KeyEvent.KEYCODE_BUTTON_THUMBR)
        settle { shows("RAM em uso") }
        assertTrue(shows("sem serviço Valhalla"))
        press(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        assertNull(startedPackage())
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle { !shows("RAM em uso") }
        assertFocused("Hades")
        press(KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_THUMBR)
        settle { !shows("RAM em uso") }
        assertFocused("Hades")
    }

    @Test
    fun drawerOpensByTouchAndSwipe() {
        assertFocused("Adicionar jogos")
        rule.onNodeWithContentDescription("Abrir desempenho").performTouchInput { click() }
        settle { shows("RAM em uso") }
        rule.onNodeWithContentDescription("Fechar desempenho").performTouchInput { click() }
        settle { !shows("RAM em uso") }
        rule.onRoot().performTouchInput { swipeLeft(startX = width - 22f, endX = width * .55f) }
        settle { shows("RAM em uso") }
        press(KeyEvent.KEYCODE_BUTTON_B)
        settle { !shows("RAM em uso") }
    }

    @Test
    fun everyPageStartsFocusedAndBGoesBack() {
        addRoms()
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertFocused("Jogar")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
        menu(0, 1)
        assertFocused("Chrono Trigger")
        menu(1, 2)
        assertFocused("Configurações")
        menu(2, 4)
        assertFocused("Abrir ajustes do aparelho")
        menu(4, 5)
        assertFocused("Adicionar pasta")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFalse(rule.activity.isFinishing)
    }

    @Test
    fun aPlaysAtOnceAndTheGameBecomesContinuar() {
        addRoms()
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFocused("Okami")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("xyz.aethersx2.android", startedPackage())
        settle { shows("Jogos recentes") }
        assertFocused("Okami")
    }

    @Test
    fun missingEmulatorIsExplainedAndNothingOpens() {
        addRoms()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFocused("Hades")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("Falta um emulador de Nintendo Switch"))
        assertNull(startedPackage())
        assertFalse(shows("Jogos recentes"))
    }

    @Test
    fun xOpensOptionsAndBReturnsToTheSameCard() {
        addRoms()
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFocused("Lumines")
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertFocused("Jogar")
        press(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("★ Favorito")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("★ Lumines")
    }

    /** Seen on the Odin: LB on the first tab went to the last, on the right (31/12/2026). */
    @Test
    fun theTabsOfTheHomePageStopAtBothEnds() {
        addRoms()
        fun open() = rule.onAllNodes(androidx.compose.ui.test.isSelected()).fetchSemanticsNodes().joinToString { it.config.toString() }
        press(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L1)
        settle { "Favoritos" in open() }
        press(KeyEvent.KEYCODE_BUTTON_R1)
        settle { "Plataformas" in open() }
        press(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R1)
        settle { "Aplicativos" in open() }
        press(KeyEvent.KEYCODE_BUTTON_L1)
        settle { "Plataformas" in open() }
        assertFocused("Chrono Trigger")
    }

    @Test
    fun foldersStayBehindOneRowAndLeaveOnlyWhenConfirmed() {
        addRoms()
        menu(0, 5)
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Pastas")
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Pastas da biblioteca") }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Tirar esta pasta da biblioteca?") }
        press(KeyEvent.KEYCODE_BUTTON_A) // the marked answer is to cancel
        assertFocused("Pastas")
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        settle { !shows("Pastas") }
        assertFocused("Adicionar pasta") // the row went away: the controller is not left without a place
    }

    @Test
    fun scrolledListsStillStartFocusedAndXForgetsOldPages() {
        addRoms()
        repeat(5) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFocused("Shadow of the Colossus")
        menu(0, 5)
        assertFocused("Adicionar pasta")
        press(KeyEvent.KEYCODE_BUTTON_X) // nothing here has options
        assertFocused("Adicionar pasta")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
        press(KeyEvent.KEYCODE_BUTTON_X)
        settle { shows("Super Nintendo") && shows("Favoritar") }
    }

    @Test
    fun ySearchesWithoutAccentsAndPlays() {
        addRoms()
        press(KeyEvent.KEYCODE_BUTTON_Y)
        search("configuracoes", "Configurações")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("com.android.settings", startedPackage())
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
    }

    @Test
    fun xErasesWhileSearchingAndBGoesHome() {
        addRoms()
        assertFalse("nada para onde voltar", rule.onAllNodes(hasText("Voltar")).fetchSemanticsNodes().isNotEmpty())
        press(KeyEvent.KEYCODE_BUTTON_Y)
        assertFocused("Tecla a")
        assertFalse(shows("Apagar\n"))
        press(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Nenhum resultado") }
        press(KeyEvent.KEYCODE_BUTTON_X)
        settle { shows("resultado") && !shows("Nenhum resultado") }
        assertFocused("Tecla b")
        assertTrue(rule.onAllNodes(hasText("Voltar")).fetchSemanticsNodes().isNotEmpty())
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
    }

    @Test
    fun triggersJumpByLetterInTheLibrary() {
        addRoms()
        press(KeyEvent.KEYCODE_BUTTON_R2) // no list of letters on the home page
        assertFocused("Chrono Trigger")
        menu(0, 1)
        assertFocused("Chrono Trigger")
        assertTrue(shows("Letra"))
        press(KeyEvent.KEYCODE_BUTTON_R2)
        assertFocused("Hades")
        rule.runOnUiThread { repeat(3) { rule.activity.gamepad.triggers(0f, 1f) } } // held: one jump
        assertFocused("Lumines")
        rule.runOnUiThread { rule.activity.gamepad.triggers(0f, 0f) }
        press(KeyEvent.KEYCODE_BUTTON_L2)
        assertFocused("Hades")
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertFocused("Jogar")
        press(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Hades")
    }

    @Test
    fun holdingADoesNotPressTheNextPage() {
        assertFocused("Adicionar jogos")
        press(KeyEvent.KEYCODE_BUTTON_A)
        repeat(3) { send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, repeat = it + 1) }
        assertFocused("Adicionar pasta")
        assertNull(shadowOf(rule.activity).nextStartedActivityForResult)
    }

    @Test
    fun ultraIsReachableWithTheControllerOnly() {
        addRoms()
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertFocused("Jogar")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Desempenho")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Modo de energia")
        press(KeyEvent.KEYCODE_BUTTON_A)
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_BUTTON_A)
        settle { shows("Só tem efeito na ROM Valhalla") } // no question in between
        assertFocused("Modo de energia")
    }

    @Test
    fun aGamesPagesGoBackToWhereTheyWereOpened() {
        addRoms()
        press(KeyEvent.KEYCODE_BUTTON_X)
        assertFocused("Jogar")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        assertFocused("Controles")
        assertTrue(shows("Padrão"))
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Mapear toques")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Turbo em A")
        press(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_UP)
        assertFocused("Jogar")
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertFocused("Trocar capa")
        assertFalse("out of the way", shows("Favoritar"))
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Mais opções")
        press(KeyEvent.KEYCODE_BUTTON_B)
        assertFocused("Chrono Trigger")
        press(KeyEvent.KEYCODE_BUTTON_X) // from the start again
        assertFocused("Jogar")
    }

    /** Android's Home button, with a game (or nothing) in front of the launcher. */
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

    @Test
    fun homeDuringAGameOffersToGoBackWithoutReloading() {
        startOkami()
        home(fromGame = true)
        assertFocused("Voltar ao jogo")
        press(KeyEvent.KEYCODE_BUTTON_A)
        val back = shadowOf(rule.activity).nextStartedActivity
        assertEquals("xyz.aethersx2.android", back.component?.packageName)
        assertEquals(Intent.ACTION_MAIN, back.action) // the icon's intent: no ROM, no clear task
        assertNull(back.clipData)
        assertEquals(0, back.flags and Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }

    @Test
    fun closingAnOpenGameAsksFirst() {
        startOkami()
        home(fromGame = true)
        assertFocused("Voltar ao jogo")
        press(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFocused("Começar de novo")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("será perdido"))
        assertNull(startedPackage())
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shadowOf(rule.activity).nextStartedActivity.clipData != null) // the ROM again

        home(fromGame = true)
        press(KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFocused("Começar de novo")
        press(KeyEvent.KEYCODE_BUTTON_A) // one confirmation is not a standing permission
        assertNull(startedPackage())
        press(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_B)

        home(fromGame = true)
        assertFocused("Voltar ao jogo")
        press(KeyEvent.KEYCODE_BUTTON_Y)
        search("colossus", "Shadow of the Colossus") // same emulator
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertTrue(shows("Okami está aberto"))
        assertNull(startedPackage())
        press(KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("xyz.aethersx2.android", startedPackage())
    }

    @Test
    fun aGameThatClosedItselfIsNotOffered() {
        startOkami()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle { shows("Jogos recentes") }
        home(fromGame = false) // Home inside the launcher proves nothing
        assertFocused("Okami")
        assertFalse(shows("Voltar ao jogo"))
    }

    @Test
    fun homeReturnsToTheStartFromAnywhere() {
        addRoms()
        menu(0, 5)
        assertFocused("Adicionar pasta")
        assertFalse(shows("Opções"))
        press(KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R1) // two subjects down, the last
        assertFocused("Wi-Fi")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(Settings.ACTION_WIFI_SETTINGS, shadowOf(rule.activity).nextStartedActivity.action)
        home(fromGame = false)
        assertFocused("Chrono Trigger")
        assertTrue(shows("Opções"))
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun portalHomeFrames() {
        fun frame(name: String) {
            rule.mainClock.advanceTimeBy(1000)
            rule.waitForIdle()
            rule.runOnUiThread {
                val view = rule.activity.window.decorView
                val bitmap = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                assertTrue(view.width in 1919..1920 && view.height == 1080)
                canvas.scale(1920f / view.width, 1f)
                view.draw(canvas)
                val file = java.io.File("build/portal/$name.png")
                requireNotNull(file.parentFile).mkdirs()
                file.outputStream().use {
                    assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
                bitmap.recycle()
            }
        }
        assertFocused("Adicionar jogos")
        frame("inicio")
        addRoms()
        frame("biblioteca")
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFocused("Okami")
        press(KeyEvent.KEYCODE_BUTTON_A)
        assertEquals("xyz.aethersx2.android", startedPackage())
        home(fromGame = true)
        assertFocused("Voltar ao jogo")
        frame("retomar")
    }
}
