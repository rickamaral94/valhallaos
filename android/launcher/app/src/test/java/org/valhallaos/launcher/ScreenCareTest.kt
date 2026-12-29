package org.valhallaos.launcher

import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.ui.unit.IntOffset
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.ui.ScreenCare
import java.time.Duration
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class ScreenCareTest {
    @get:Rule
    val device = FakeDevice()

    private val care = ScreenCare(InstrumentationRegistry.getInstrumentation().targetContext)
    private fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test
    fun everyStepIsSmallAndNoPlaceRepeatsInALap() {
        val lap = (0 until 16).map { ScreenCare.placeAt(it * ScreenCare.STEP_MS) }
        assertEquals(16, lap.toSet().size)
        assertEquals(lap.first(), ScreenCare.placeAt(16 * ScreenCare.STEP_MS))
        (lap + lap.first()).zipWithNext { a, b -> assertEquals(3, abs(a.x - b.x) + abs(a.y - b.y)) }
        assertTrue(lap.all { abs(it.x) <= ScreenCare.REACH && abs(it.y) <= ScreenCare.REACH })
    }

    @Test
    fun darkensAloneAndTheFirstPressOnlyLights() {
        care.start()
        pass(ScreenCare.DARK_MS - 1_000)
        assertFalse(care.dark)
        assertFalse(care.touched())
        pass(ScreenCare.DARK_MS - 1_000)
        assertFalse("counts from the last press", care.dark)
        pass(1_000)
        assertTrue(care.dark)
        assertTrue(care.touched())
        assertFalse(care.dark)
    }

    @Test
    fun movesWithTheLauncherInFrontOnly() {
        care.start()
        val first = care.shift
        pass(ScreenCare.STEP_MS)
        assertNotEquals(first, care.shift)
        care.stop() // a game opened
        val left = care.shift
        pass(5 * ScreenCare.STEP_MS)
        assertEquals(left, care.shift)
        assertFalse(care.dark)
    }

    @Test
    fun turnedOffItStaysOffAndStill() {
        care.start()
        care.toggle()
        pass(5 * ScreenCare.STEP_MS)
        assertEquals(IntOffset.Zero, care.shift)
        assertFalse(care.dark)
        assertFalse(ScreenCare(InstrumentationRegistry.getInstrumentation().targetContext).on)
    }

    @Test
    fun aPressInTheDarkDoesNotReachThePage() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val shared = ScreenCare.of(activity)
        fun key(code: Int, action: Int) = activity.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 1, 0, 0, InputDevice.SOURCE_GAMEPAD))
        shared.start()
        pass(ScreenCare.DARK_MS)
        assertTrue(shared.dark)
        assertTrue(key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_DOWN))
        assertFalse(shared.dark)
        assertTrue(key(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.ACTION_UP))
        assertEquals("no game opened", null, shadowOf(activity).nextStartedActivity)
        shared.stop()
    }
}
