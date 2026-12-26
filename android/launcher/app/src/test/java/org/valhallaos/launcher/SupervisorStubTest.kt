package org.valhallaos.launcher

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.StubSupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest.ApplyProfile
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.valhallaos.launcher.supervisor.UltraGate

/** Pure JVM tests for the four modes and the stub's default-deny validation. */
class SupervisorStubTest {

    private val game = "com.example.game"

    @Test
    fun ultraIsPerformanceWithGpuOverclock() {
        assertEquals(PowerProfile.PERFORMANCE.cpuPrimeMaxKhz, PowerProfile.ULTRA.cpuPrimeMaxKhz)
        assertEquals(680, PowerProfile.PERFORMANCE.gpuMaxMhz)
        assertEquals(719, PowerProfile.ULTRA.gpuMaxMhz)
    }

    @Test
    fun ultraRequiresOptInChargingBatteryAndValidSensor() {
        assertNotNull(UltraGate.denialReason(false, 80, true, 55f)) // no opt-in
        assertNotNull(UltraGate.denialReason(true, 80, false, 55f)) // not charging
        assertNotNull(UltraGate.denialReason(true, 39, true, 55f)) // battery below 40%
        assertNotNull(UltraGate.denialReason(true, 80, true, null)) // invalid sensor
        assertNotNull(UltraGate.denialReason(true, 80, true, 71f)) // too hot to start
        assertNull(UltraGate.denialReason(true, 40, true, 70f)) // exactly at the gates
    }

    @Test
    fun stubDeniesBlankPackageAndUnknownRefresh() = runBlocking {
        val stub = StubSupervisorClient()
        assertTrue(stub.request(ApplyProfile("", PowerProfile.ECO, 60)) is SupervisorResult.Denied)
        assertTrue(stub.request(ApplyProfile(game, PowerProfile.ECO, 120)) is SupervisorResult.Denied)
        assertEquals(60, PowerProfile.ECO.refreshOrDefault(120))
    }

    @Test
    fun ultraCannotSkipTheOptIn() = runBlocking {
        val stub = StubSupervisorClient()
        assertTrue(stub.request(ApplyProfile(game, PowerProfile.ULTRA, 120)) is SupervisorResult.Denied)
        val accepted = stub.request(ApplyProfile(game, PowerProfile.ULTRA, 120, ultraOptIn = true))
        val state = (accepted as SupervisorResult.Accepted).state
        assertEquals(PowerProfile.ULTRA, state.activeProfile)
        assertTrue(state.simulated)
    }

    @Test
    fun everyModeAcceptsItsDefaultRefresh() = runBlocking {
        for (mode in PowerProfile.entries) {
            val result = StubSupervisorClient()
                .request(ApplyProfile(game, mode, mode.defaultRefreshHz, ultraOptIn = true))
            assertEquals(mode, (result as SupervisorResult.Accepted).state.activeProfile)
        }
    }
}
