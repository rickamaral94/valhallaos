package org.valhallaos.launcher

import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.valhallaos.launcher.data.Library

/** The recent games glide to their place: never past it, to come back a moment later (Odin, 29/12/2026). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class ShelfMotionTest {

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

    private fun left() = rule.onNode(isFocused()).fetchSemanticsNode().positionInRoot.x

    /** Where the selected card is, frame by frame, from the press until it rests. */
    private fun glide(code: Int): List<Float> {
        rule.runOnUiThread {
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
            }
        }
        return List(90) {
            rule.mainClock.advanceTimeByFrame()
            left()
        }
    }

    @Test
    fun theSelectedCardNeverPassesItsPlace() {
        rule.waitUntil(8_000) {
            rule.waitForIdle()
            rule.onAllNodes(hasContentDescription("Okami")).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodes(isFocused()).fetchSemanticsNodes().size == 1
        }
        val place = left()
        rule.mainClock.autoAdvance = false
        repeat(3) { step ->
            val path = glide(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals("right $step rests in place: $path", place, path.last(), 1f)
            assertTrue("right $step goes past: $path", path.min() >= place - 2f)
        }
        repeat(3) { step ->
            val path = glide(KeyEvent.KEYCODE_DPAD_LEFT)
            assertEquals("left $step rests in place: $path", place, path.last(), 1f)
            assertTrue("left $step goes past: $path", path.max() <= place + 2f)
        }
    }

    private fun name() = rule.onNode(isFocused()).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].first()

    /** A held button repeats every 50 ms, much faster than a card glides. */
    @Test
    fun noFastPressIsLost() {
        rule.waitUntil(8_000) {
            rule.waitForIdle()
            rule.onAllNodes(hasContentDescription("Okami")).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodes(isFocused()).fetchSemanticsNodes().size == 1
        }
        rule.mainClock.autoAdvance = false
        fun hold(code: Int, times: Int) = List(times) {
            rule.runOnUiThread {
                for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    rule.activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
                }
            }
            repeat(3) { rule.mainClock.advanceTimeByFrame() }
            name()
        }
        val start = name()
        val right = hold(KeyEvent.KEYCODE_DPAD_RIGHT, 5)
        assertEquals("$start $right", 5, right.toSet().size)
        val left = hold(KeyEvent.KEYCODE_DPAD_LEFT, 5)
        assertEquals("$right, back: $left", right.reversed().drop(1) + start, left)
    }
}
