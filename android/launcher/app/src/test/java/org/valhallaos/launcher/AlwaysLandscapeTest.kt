package org.valhallaos.launcher

import android.content.pm.ActivityInfo
import android.provider.Settings
import android.view.WindowManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.valhallaos.launcher.console.AlwaysLandscape

/** That the window beats an app only a device tells. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class AlwaysLandscapeTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun setting(key: String) = Settings.System.getInt(app.contentResolver, key, -1)

    @Test
    fun theSameSideFromEveryPosition() {
        // The Portal: 1080 x 1920 when its panel is not turned.
        assertEquals(1, AlwaysLandscape.side(1080, 1920, 0))
        assertEquals(1, AlwaysLandscape.side(1920, 1080, 1))
        assertEquals(1, AlwaysLandscape.side(1080, 1920, 2))
        assertEquals(1, AlwaysLandscape.side(1920, 1080, 3))
        // A panel that is already wide.
        assertEquals(0, AlwaysLandscape.side(1920, 1080, 0))
        assertEquals(0, AlwaysLandscape.side(1080, 1920, 1))
    }

    @Test
    fun locksAndAsksForLandscapeOnce() {
        ShadowSettings.setCanDrawOverlays(true)
        Settings.System.putInt(app.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        val landscape = AlwaysLandscape(app)
        landscape.start()
        assertEquals(0, setting(Settings.System.ACCELEROMETER_ROTATION))
        val window = landscape.window
        assertNotNull(window)
        val asked = window!!.layoutParams as WindowManager.LayoutParams
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, asked.screenOrientation)
        landscape.start()
        assertSame(window, landscape.window)
    }

    @Test
    fun withoutPermissionToShowTheLockStays() {
        ShadowSettings.setCanDrawOverlays(false)
        Settings.System.putInt(app.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        val landscape = AlwaysLandscape(app)
        landscape.start()
        assertEquals(0, setting(Settings.System.ACCELEROMETER_ROTATION))
        assertNull(landscape.window)
    }
}
