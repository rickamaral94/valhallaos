package org.valhallaos.launcher

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.valhallaos.launcher.supervisor.LightMode
import org.valhallaos.launcher.supervisor.StickLights
import org.valhallaos.launcher.supervisor.StickState
import org.valhallaos.launcher.supervisor.valhallad

@RunWith(RobolectricTestRunner::class)
class StickLightsTest {
    private val mine = "#2BE0D8,#FF0000"
    private var odin: StickState? = StickState("1,1", mine)
    private var writes = 0
    private var stuck = false
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("l", Context.MODE_PRIVATE)
    private fun start() = StickLights({ wanted -> if (wanted != null) { writes++; if (!stuck) odin = wanted }; odin }, prefs)
    private val lights = start()

    @Test fun `the person's colours come back`() = runBlocking {
        lights.paint(0xFF112233.toInt())
        lights.paint(0xFF445566.toInt())
        assertEquals("#445566,#445566", odin?.colors)
        lights.choose(LightMode.DEVICE)
        assertEquals(mine, odin?.colors)
        lights.paint(0x112233)
        assertEquals(mine, odin?.colors)
    }

    @Test fun `a colour chosen in the AYN menu wins, even with the launcher ended`() = runBlocking {
        lights.paint(0x112233)
        odin = StickState("1,1", "#ABCDEF,#ABCDEF")
        val again = start()
        again.paint(0x445566)
        assertEquals(LightMode.DEVICE, again.mode)
        assertEquals("#ABCDEF,#ABCDEF", odin?.colors)
    }

    @Test fun `off stays off until asked`() = runBlocking {
        odin = StickState("0,0", mine)
        lights.paint(0x112233)
        assertEquals(0, writes)
        lights.choose(LightMode.POWER)
        assertEquals(StickState("1,1", mine), odin)
        lights.toggle()
        assertEquals("0,0", odin?.on)
    }

    @Test fun `the same colour is written once`() = runBlocking {
        repeat(3) { lights.paint(0x112233) }
        assertEquals(1, writes)
    }

    @Test fun `a refused colour is not taken for the person's choice`() = runBlocking {
        stuck = true
        lights.paint(0x112233)
        lights.refresh()
        assertEquals(LightMode.GAME, lights.mode)
        assertEquals(mine, odin?.colors)
    }

    @Test fun `on Valhalla OS the service paints, and keeps the brightness`() = runBlocking {
        val original = valhallad
        val asked = mutableListOf<String>()
        var light = "1:33:2BE0D8:FF0000"
        valhallad = { line ->
            asked += line
            if (line.startsWith("light set=")) light = line.removePrefix("light set=")
            """{"ok":true,"light":"$light"}"""
        }
        try {
            val sticks = StickLights(StickLights::askSystem, prefs)
            sticks.paint(0x112233)
            assertEquals("light set=1:33:112233:112233", asked.last())
            sticks.brighten()
            assertEquals("1:50:112233:112233", light)
            sticks.toggle()
            assertEquals("0:50:112233:112233", light)
            sticks.choose(LightMode.DEVICE)
            assertEquals("1:50:2BE0D8:FF0000", light)
            repeat(3) { sticks.brighten() } // 75, 100 and round again
            assertEquals(10, sticks.state?.level)
            valhallad = { """{"ok":false,"error":"este aparelho não tem luzes nos analógicos"}""" }
            sticks.refresh()
            assertNull(sticks.state)
            valhallad = { throw java.io.IOException("parado") }
            sticks.toggle()
            assertNull(sticks.state)
        } finally {
            valhallad = original
        }
    }

    @Test fun `an old Ponte offers nothing`() = runBlocking {
        odin = null
        lights.paint(0x112233)
        lights.choose(LightMode.POWER)
        assertEquals(0, writes)
        assertNull(lights.state)
    }
}
