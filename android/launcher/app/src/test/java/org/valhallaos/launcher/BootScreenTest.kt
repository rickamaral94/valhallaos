package org.valhallaos.launcher

import android.app.Application
import android.app.KeyguardManager
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.lock.BootScreen
import org.valhallaos.launcher.lock.LockActivity
import org.valhallaos.launcher.lock.LockScreen
import java.time.Duration

/** The V stays in front of Android's lock until ours comes, and never for good. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BootScreenTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val started get() = shadowOf(app as Application).nextStartedActivity?.component?.className
    private val home = MainActivity::class.java.name

    @Before
    fun locked() = shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)

    @Test
    fun itWaitsForOurLockScreen() {
        val screen = Robolectric.buildActivity(BootScreen::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(LockActivity::class.java.name, started)
        screen.pause().stop()
        assertNull("the launcher would jump in front of the lock", started)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        screen.restart().start().resume()
        assertEquals(home, started)
    }

    @Test
    fun itGivesUpByItself() {
        Robolectric.buildActivity(BootScreen::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(LockActivity::class.java.name, started)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
        assertEquals(home, started)
    }

    @Test
    fun withoutOurLockScreenItDoesNotCover() {
        LockScreen.toggle(app)
        Robolectric.buildActivity(BootScreen::class.java).setup()
        assertEquals(home, started)
    }
}
