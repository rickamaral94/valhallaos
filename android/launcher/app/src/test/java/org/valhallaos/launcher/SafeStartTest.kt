package org.valhallaos.launcher

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowActivityManager
import org.valhallaos.launcher.lock.SafeActivity
import org.valhallaos.launcher.lock.SafeStart
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SafeStartTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val packages get() = context.packageManager

    @Before fun console() = shadowOf(packages).setSystemFeature(SUPERVISOR_FEATURE, true)

    private val handler = Thread.getDefaultUncaughtExceptionHandler()

    @After fun reset() { // the object outlives each test
        SafeStart.again(context)
        shadowOf(packages).setSystemFeature(SUPERVISOR_FEATURE, false)
        SafeStart.check(context)
        Thread.setDefaultUncaughtExceptionHandler(handler)
    }

    private fun fall(reason: Int = ApplicationExitInfo.REASON_CRASH, ago: Long = 1_000) =
        shadowOf(context.getSystemService(ActivityManager::class.java)).addApplicationExitInfo(
            ShadowActivityManager.ApplicationExitInfoBuilder.newBuilder().setProcessName(context.packageName).setReason(reason)
                .setTimestamp(System.currentTimeMillis() - ago).build(),
        )

    private fun state(name: String) = packages.getComponentEnabledSetting(ComponentName(context.packageName, name))

    private fun check(): Boolean {
        SafeStart.check(context)
        return SafeStart.on
    }

    @Test fun `only falls in a row count`() {
        repeat(9) { fall(ApplicationExitInfo.REASON_LOW_MEMORY) } // behind a heavy game: normal
        assertFalse(check())
        repeat(5) { fall(ago = 10 * 60_000L) }
        repeat(2) { fall() }
        assertFalse(check())
        fall(ApplicationExitInfo.REASON_ANR)
        assertTrue(check())
        assertTrue("continua até alguém mandar tentar", check())
    }

    @Test fun `the console keeps a home and the way back works`() {
        repeat(3) { fall() }
        assertTrue(check())
        val page = Robolectric.buildActivity(SafeActivity::class.java).setup()
        assertEquals("a página fica até alguém escolher", PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, state("org.valhallaos.launcher.MainActivity"))
        SafeStart.stepAside(context)
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state("org.valhallaos.launcher.MainActivity"))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, state("org.valhallaos.launcher.lock.SafeIcon"))
        page.destroy()
        SafeStart.again(context)
        assertFalse("vale já neste processo", SafeStart.on)
        assertFalse("as quedas antigas não contam mais", check())
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, state("org.valhallaos.launcher.MainActivity"))
        assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, state("org.valhallaos.launcher.lock.SafeIcon"))
    }

    @Test fun `falls we note ourselves count too`() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            assertFalse(check())
            assertTrue("anota a queda no lugar do aviso do Android", Thread.getDefaultUncaughtExceptionHandler() !== before)
            repeat(2) { SafeStart.noteFall(context) }
            assertFalse(check())
            SafeStart.noteFall(context)
            assertTrue(check())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test fun `a new version tries by itself`() {
        repeat(3) { fall() }
        assertTrue(check())
        val me = shadowOf(packages).getInternalMutablePackageInfo(context.packageName)
        me.longVersionCode += 1
        assertFalse(check())
        me.longVersionCode -= 1
    }

    @Test fun `somewhere else nothing changes`() {
        shadowOf(packages).setSystemFeature(SUPERVISOR_FEATURE, false)
        repeat(5) { fall() }
        assertFalse(check())
    }
}
