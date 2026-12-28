package org.valhallaos.launcher

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.StubSupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest
import org.valhallaos.launcher.supervisor.SupervisorRequest.SetGlobal
import org.valhallaos.launcher.supervisor.SupervisorRequest.StartGame
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.valhallaos.launcher.supervisor.UltraGate

/** The four modes and the preview used outside Valhalla OS. */
class SupervisorStubTest {

    private val game = "com.example.game"

    private suspend fun StubSupervisorClient.accepted(request: SupervisorRequest) =
        (request(request) as SupervisorResult.Accepted).state

    @Test
    fun ultraIsPerformanceWithGpuOverclock() {
        assertEquals(PowerProfile.PERFORMANCE.cpuPrimeMaxKhz, PowerProfile.ULTRA.cpuPrimeMaxKhz)
        assertEquals(680, PowerProfile.PERFORMANCE.gpuMaxMhz)
        assertEquals(692, PowerProfile.ULTRA.gpuMaxMhz)
    }

    @Test
    fun ultraRequiresConfirmationBatteryAndValidSensor() {
        assertNotNull(UltraGate.denialReason(false, 80, 55))
        assertNotNull(UltraGate.denialReason(true, 39, 55))
        assertNotNull(UltraGate.denialReason(true, 80, null))
        assertNotNull(UltraGate.denialReason(true, 80, 71))
        assertNull(UltraGate.denialReason(true, 40, 70)) // exactly at the gates
    }

    @Test
    fun choicesAreSavedAndUnknownOnesIgnored() {
        for (mode in PowerProfile.entries) for (hz in mode.refreshHzOptions) {
            assertEquals(PowerChoice(mode, hz), PowerChoice.parse(PowerChoice(mode, hz).save()))
        }
        for (bad in listOf("", "eco", "eco:120", "turbo:60", "ultra:x")) assertNull(bad, PowerChoice.parse(bad))
        assertEquals(60, PowerProfile.ECO.refreshOrDefault(120))
    }

    @Test
    fun previewBehavesLikeTheDaemon() = runBlocking {
        val stub = StubSupervisorClient()
        assertTrue(stub.isSimulated)
        assertTrue(stub.request(SetGlobal(PowerChoice(PowerProfile.ULTRA, 120))) is SupervisorResult.Denied)
        assertTrue(stub.request(SetGlobal(PowerChoice(PowerProfile.ECO, 120))) is SupervisorResult.Denied)
        assertTrue(stub.request(StartGame("", PowerChoice(PowerProfile.ECO, 60))) is SupervisorResult.Denied)
        stub.accepted(SetGlobal(PowerChoice(PowerProfile.ECO, 60)))
        val ultra = PowerChoice(PowerProfile.ULTRA, 120)
        assertEquals(PowerProfile.PERFORMANCE, stub.accepted(StartGame(game, ultra)).active.mode)
        assertEquals(ultra, stub.accepted(StartGame(game, ultra, ultraConfirmed = true)).active)
        assertEquals(PowerProfile.ECO, stub.accepted(SupervisorRequest.EndGame).active.mode)
    }
}
