package org.valhallaos.launcher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import org.robolectric.annotation.GraphicsMode
import org.valhallaos.launcher.console.PadButton
import org.valhallaos.launcher.console.PadCheck
import org.valhallaos.launcher.console.PadTest
import org.valhallaos.launcher.console.VolumeOverlay
import java.io.File

/** The controller test, with the codes and axes of the Portal's own pad on LineageOS. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class PadTestTest {
    @get:Rule
    val rule = createAndroidComposeRule<PadTest>()

    private fun key(code: Int, action: Int, heldMs: Long = 0) = rule.runOnUiThread {
        rule.activity.dispatchKeyEvent(KeyEvent(0, heldMs, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
    }

    private fun press(code: Int, heldMs: Long = 50) {
        key(code, KeyEvent.ACTION_DOWN)
        key(code, KeyEvent.ACTION_UP, heldMs)
        rule.waitForIdle()
    }

    private fun move(vararg axes: Pair<Int, Float>) {
        val pointer = MotionEvent.PointerProperties().apply { id = 0 }
        val coords = MotionEvent.PointerCoords().apply { axes.forEach { (axis, value) -> setAxisValue(axis, value) } }
        val event = MotionEvent.obtain(
            0, 0, MotionEvent.ACTION_MOVE, 1, arrayOf(pointer), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_JOYSTICK, 0,
        )
        rule.runOnUiThread { assertTrue("no synthetic D-pad from it", rule.activity.dispatchGenericMotionEvent(event)) }
        rule.waitForIdle()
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

    private fun restart() = rule.onNodeWithContentDescription("Recomeçar o teste").performClick().also { rule.waitForIdle() }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun everyButtonAndStick() {
        restart()
        rule.onNodeWithText("0 de 24 reconhecidos").assertIsDisplayed()
        press(KeyEvent.KEYCODE_BUTTON_C)
        rule.onNodeWithContentDescription("M1: reconhecido").assertIsDisplayed()
        rule.onNodeWithContentDescription("M2: falta").assertIsDisplayed()
        move(MotionEvent.AXIS_X to .95f, MotionEvent.AXIS_LTRIGGER to .6f, MotionEvent.AXIS_HAT_X to -1f)
        rule.onNodeWithContentDescription("L2: reconhecido").assertIsDisplayed()
        rule.onNodeWithContentDescription("Esquerda: reconhecido").assertIsDisplayed()
        frame("44-testar-controle")
        for (button in PadButton.entries) press(button.codes[0])
        for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f, .2f to 0f)) {
            move(MotionEvent.AXIS_X to x, MotionEvent.AXIS_Y to y, MotionEvent.AXIS_Z to x / 4, MotionEvent.AXIS_RZ to y / 4)
        }
        rule.onNodeWithText("23 de 24 reconhecidos").assertIsDisplayed()
        rule.onNodeWithText("Solto, fica a 20% do centro. Calibre.").assertIsDisplayed()
        for ((x, y) in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f, .06f to 0f)) {
            move(MotionEvent.AXIS_Z to x, MotionEvent.AXIS_RZ to y)
        }
        rule.onNodeWithText("Tudo reconhecido").assertIsDisplayed()
        press(KeyEvent.KEYCODE_ASSIST)
        val name = KeyEvent.keyCodeToString(KeyEvent.KEYCODE_ASSIST).removePrefix("KEYCODE_") // a number here, the name on a device
        rule.onNodeWithText("Também recebido: $name").assertIsDisplayed()
        frame("45-controle-completo")
        assertFalse("nothing above leaves the page", rule.activity.isFinishing)
        restart()
        rule.onNodeWithText("0 de 24 reconhecidos").assertIsDisplayed()
    }

    @Test
    fun onlyHeldBLeaves() {
        press(KeyEvent.KEYCODE_BUTTON_B)
        press(KeyEvent.KEYCODE_BACK)
        assertFalse(rule.activity.isFinishing)
        key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_DOWN)
        assertFalse(rule.activity.isFinishing)
        key(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.ACTION_UP, PadTest.HOLD_MS)
        assertTrue(rule.activity.isFinishing)
    }

    @Test
    fun homeIsTestedOnce() {
        restart()
        val app = shadowOf(rule.activity.application)
        while (app.nextStartedActivity != null) Unit
        rule.runOnUiThread { assertTrue(PadTest.homePressed(rule.activity)) }
        assertEquals(PadTest::class.java.name, app.nextStartedActivity?.component?.className)
        rule.runOnUiThread { assertFalse("the second one goes home", PadTest.homePressed(rule.activity)) }
        assertNull(app.nextStartedActivity as Intent?)
    }

    @Test
    fun theVolumeKeysComeAnotherWay() {
        restart()
        val volume = VolumeOverlay(rule.activity.application)
        rule.runOnUiThread { volume.key(AudioManager.ADJUST_RAISE) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Volume +: reconhecido").assertIsDisplayed()
        rule.onNodeWithContentDescription("Volume −: falta").assertIsDisplayed()
        rule.runOnUiThread { volume.key(AudioManager.ADJUST_SAME) }
        rule.waitForIdle()
        rule.onNodeWithText("1 de 24 reconhecidos").assertIsDisplayed()
    }

    @Test
    fun aHatAndAKeyAreTheSameButton() {
        val check = PadCheck()
        check.key(KeyEvent.KEYCODE_BUTTON_L2, true)
        check.axes({ 0f }, MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ)
        assertTrue("an axis that did not move releases nothing", PadButton.L2 in check.held)
        check.key(KeyEvent.KEYCODE_BUTTON_L2, false)
        assertEquals(setOf(PadButton.L2), check.seen)
        assertTrue(check.held.isEmpty())
    }
}
