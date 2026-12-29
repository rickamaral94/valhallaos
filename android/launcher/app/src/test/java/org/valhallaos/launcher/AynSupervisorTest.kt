package org.valhallaos.launcher

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.AynSettings
import org.valhallaos.launcher.supervisor.AynSupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.valhallaos.launcher.supervisor.SupervisorState

@RunWith(RobolectricTestRunner::class)
class AynSupervisorTest {
    private var odin = AynSettings(0, 4, 120)
    private var stuck: Int? = null // a kernel that does not follow
    private var ceiling: String? = null // teto.sh is not running
    private var heat: String? = null
    private val client = AynSupervisorClient(
        exchange = { wanted ->
            val linked = wanted != null && wanted.mode != odin.mode
            wanted?.let { odin = it }
            odin.also { if (linked && it.mode == 0) odin = it.copy(fan = 0) } // AYN stops the fan in Normal
        },
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("t", Context.MODE_PRIVATE),
        gpuFloor = { stuck ?: mapOf(0 to 4, 1 to 2, 2 to 1)[odin.mode] },
        meters = { null },
        ceiling = { ceiling },
        heat = { heat },
        gpuTopMhz = 692,
    )

    private fun ask(r: SupervisorRequest): SupervisorState = runBlocking { (client.request(r) as SupervisorResult.Accepted).state }
    private fun game(mode: PowerProfile, hz: Int = 120) = SupervisorRequest.StartGame("j", PowerChoice(mode, hz), true)

    @Test fun `every mode survives the trip to AYN and back`() = PowerProfile.entries.forEach { mode ->
        val choice = PowerChoice(mode, mode.defaultRefreshHz)
        assertEquals(choice, AynSupervisorClient.choiceFor(AynSupervisorClient.settingsFor(choice)))
    }

    @Test fun `the console mode returns after two games`() {
        assertTrue(ask(game(PowerProfile.PERFORMANCE)).verified)
        val second = ask(game(PowerProfile.ULTRA, 60))
        assertEquals(AynSettings(2, 4, 60), odin)
        assertEquals(PowerProfile.BALANCED, second.global.mode)
        ask(SupervisorRequest.EndGame)
        assertEquals(AynSettings(0, 4, 120), odin)
        ask(SupervisorRequest.EndGame) // every return to the launcher asks it
        assertEquals(AynSettings(0, 4, 120), odin)
    }

    @Test fun `a change made in AYN's menu during the game stays`() {
        ask(game(PowerProfile.ULTRA))
        odin = AynSettings(1, 5, 120)
        assertEquals(PowerProfile.PERFORMANCE, ask(SupervisorRequest.EndGame).global.mode)
        assertEquals(AynSettings(1, 5, 120), odin)
    }

    @Test fun `a fan changed during the game does not leave the console in Ultra`() {
        ask(game(PowerProfile.ULTRA))
        odin = odin.copy(fan = 5)
        assertEquals(PowerProfile.BALANCED, ask(SupervisorRequest.EndGame).global.mode)
        assertEquals(AynSettings(0, 4, 120), odin)
    }

    @Test fun `only Ultra gets the top GPU step`() {
        ceiling = "ultra"
        val ultra = ask(SupervisorRequest.SetGlobal(PowerChoice(PowerProfile.ULTRA, 120)))
        assertTrue(ultra.verified)
        assertEquals(692, ultra.gpuMhz)
        val performance = ask(SupervisorRequest.SetGlobal(PowerChoice(PowerProfile.PERFORMANCE, 120)))
        assertFalse(performance.verified) // the ceiling is still Ultra's
        assertEquals(680, performance.gpuMhz)
    }

    @Test fun `the first heat step is told in Balanceado too, not in Eco`() {
        ceiling = "balanceado"
        heat = "1 0"
        val hot = ask(SupervisorRequest.SetGlobal(PowerChoice(PowerProfile.BALANCED, 120)))
        assertEquals("processador", hot.cooling)
        assertEquals(2342, hot.cpuMhz)
        ceiling = "eco"
        assertEquals("", ask(SupervisorRequest.SetGlobal(PowerChoice(PowerProfile.ECO, 60))).cooling)
    }

    @Test fun `heat is told only when it slows the mode down`() {
        ceiling = "ultra"
        val cool = ask(SupervisorRequest.SetGlobal(PowerChoice(PowerProfile.ULTRA, 120)))
        assertFalse(cool.limited)
        assertEquals("Ultra Performance", cool.modeLabel)
        heat = "1 0"
        val hot = ask(SupervisorRequest.Status)
        assertTrue(hot.verified && hot.limited)
        assertEquals("processador", hot.cooling)
        assertEquals("Ultra Performance · esfriando", hot.modeLabel)
        assertEquals(2726 to 692, hot.cpuMhz to hot.gpuMhz)
        heat = "2 1"
        val hotter = ask(SupervisorRequest.Status)
        assertEquals("processador e GPU", hotter.cooling)
        assertEquals(1977 to 550, hotter.cpuMhz to hotter.gpuMhz)
        heat = "1 1" // Balanced: half a step for the processor; its GPU is already that slow
        ceiling = "balanceado"
        assertEquals("processador", client.cooling())
        heat = "0 0"
        ceiling = "ultra"
        assertFalse(ask(SupervisorRequest.Status).limited)
    }

    @Test fun `without the kernel's proof it is not confirmed`() {
        stuck = 4
        assertFalse(ask(SupervisorRequest.SetGlobal(PowerChoice(PowerProfile.PERFORMANCE, 120))).verified)
    }
}
