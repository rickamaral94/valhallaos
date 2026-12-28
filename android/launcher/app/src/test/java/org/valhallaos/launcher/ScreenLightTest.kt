package org.valhallaos.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.valhallaos.launcher.supervisor.ScreenLight
import org.valhallaos.ponte.Bridge

@RunWith(RobolectricTestRunner::class)
class ScreenLightTest {
    private var odin: Int? = 250
    private var writes = 0
    private var stuck = false
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("s", Context.MODE_PRIVATE)
    private fun start() = ScreenLight({ wanted -> if (wanted != null) { writes++; if (!stuck) odin = wanted }; odin }, prefs)
    private val screen = start()

    @Test fun `half on the battery and the person's own on the charger`() = runBlocking {
        screen.toggle(plugged = true)
        assertEquals(250, odin)
        screen.sync(plugged = false)
        assertEquals(128, odin)
        assertEquals(50 to 98, screen.levels)
        screen.sync(plugged = true)
        assertEquals(250, odin)
    }

    @Test fun `each side remembers what the person set on it`() = runBlocking {
        screen.toggle(plugged = true)
        screen.sync(plugged = false)
        odin = 90
        repeat(3) { screen.sync(plugged = false) } // the launcher opened again: nothing to do
        assertEquals(90, odin)
        screen.sync(plugged = true)
        odin = 200
        screen.sync(plugged = false)
        assertEquals(90, odin)
        screen.sync(plugged = true)
        assertEquals(200, odin)
    }

    @Test fun `a cable pulled with the launcher ended counts when it is back`() = runBlocking {
        screen.toggle(plugged = true)
        val again = start()
        assertTrue(again.on)
        again.sync(plugged = false)
        assertEquals(128, odin)
    }

    @Test fun `turned on away from the charger, it dims at once`() = runBlocking {
        screen.toggle(plugged = false)
        assertEquals(128, odin)
        screen.sync(plugged = true)
        assertEquals(250, odin)
    }

    @Test fun `off and on again on the battery keeps the charger's`() = runBlocking {
        screen.toggle(plugged = true)
        screen.sync(plugged = false)
        repeat(2) { screen.toggle(plugged = false) }
        assertTrue(screen.on)
        screen.sync(plugged = true)
        assertEquals(250, odin)
    }

    @Test fun `off, it writes nothing`() = runBlocking {
        screen.sync(plugged = false)
        screen.sync(plugged = true)
        assertEquals(0, writes)
        assertFalse(screen.on)
        assertTrue(screen.available)
    }

    @Test fun `a refused change is tried again and forgets nothing`() = runBlocking {
        screen.toggle(plugged = true)
        stuck = true
        screen.sync(plugged = false)
        stuck = false
        screen.sync(plugged = false)
        assertEquals(128, odin)
        screen.sync(plugged = true)
        assertEquals(250, odin)
    }

    @Test fun `automatic brightness or an old Ponte is left alone`() = runBlocking {
        screen.toggle(plugged = true)
        odin = null
        screen.sync(plugged = false)
        assertFalse(screen.available)
        assertEquals(0, writes)
        odin = 250
        screen.sync(plugged = false)
        assertEquals(128, odin)
    }

    @Test fun `the cable's own notice is enough`() = runBlocking {
        screen.toggle(plugged = true)
        screen.watch(app, CoroutineScope(Dispatchers.Unconfined))
        fun cable(action: String, wanted: Int) {
            app.sendBroadcast(Intent(action))
            shadowOf(app.mainLooper).idle()
            val end = System.currentTimeMillis() + 5_000
            while (odin != wanted && System.currentTimeMillis() < end) Thread.sleep(10)
            assertEquals(wanted, odin)
        }
        cable(Intent.ACTION_POWER_DISCONNECTED, 128)
        cable(Intent.ACTION_POWER_CONNECTED, 250)
    }

    @Test fun `the Ponte writes only a possible brightness, and never over the automatic one`() {
        val bridge = Robolectric.setupContentProvider(Bridge::class.java, "org.valhallaos.ponte")
        val settings = app.contentResolver
        fun ask(value: Int) = bridge.call("screen", null, Bundle().apply { putInt("brightness", value) })!!.getInt("brightness")
        Settings.System.putInt(settings, "screen_brightness_mode", 0)
        assertEquals(128, ask(128))
        assertEquals(128, bridge.call("screen", null, null)!!.getInt("brightness"))
        listOf(0, 256, -1).forEach { assertThrows(IllegalArgumentException::class.java) { ask(it) } }
        assertEquals(128, Settings.System.getInt(settings, "screen_brightness"))
        Settings.System.putInt(settings, "screen_brightness_mode", 1)
        assertEquals(0, ask(200))
        assertEquals(128, Settings.System.getInt(settings, "screen_brightness"))
    }
}
