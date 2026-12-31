package org.valhallaos.launcher

import android.app.KeyguardManager
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.lock.BootLock
import org.valhallaos.launcher.lock.LockActivity
import org.valhallaos.launcher.lock.LockScreen
import org.valhallaos.launcher.lock.Updated

/** When our lock screen is asked for; that it really covers Android's only a device shows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LockScreenTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val started get() = shadowOf(app as android.app.Application).nextStartedActivity?.component?.className

    @Test
    fun itNeedsNoPin() {
        LockScreen.show(app)
        assertEquals(LockActivity::class.java.name, started)
        LockScreen.toggle(app)
        LockScreen.show(app)
        assertNull("turned off by the person", started)
    }

    @Test
    fun anUpdateBringsHomeBackButNotOverAGame() {
        shadowOf(app.packageManager).setSystemFeature("org.valhallaos.supervisor", true)
        val updated = Intent(Intent.ACTION_MY_PACKAGE_REPLACED)
        val prefs = app.getSharedPreferences("library", 0)
        Updated().onReceive(app, updated)
        assertEquals(MainActivity::class.java.name, started)
        assertNull("not locked", started)
        prefs.edit().putBoolean("inFront", false).commit()
        Updated().onReceive(app, updated)
        assertNull("a game is on screen", started)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        prefs.edit().putBoolean("inFront", true).commit()
        Updated().onReceive(app, updated)
        // the last one asked for comes first
        assertEquals("in front of it", LockActivity::class.java.name, started)
        assertEquals(MainActivity::class.java.name, started)
    }

    @Test
    fun afterARestartItCoversTheSwipe() {
        val boot = Intent(Intent.ACTION_LOCKED_BOOT_COMPLETED)
        BootLock().onReceive(app, boot)
        assertNull("nothing to cover", started)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        BootLock().onReceive(app, boot)
        assertEquals(LockActivity::class.java.name, started)
    }
}
