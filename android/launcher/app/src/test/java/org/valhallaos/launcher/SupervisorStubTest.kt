package org.valhallaos.launcher

import kotlinx.coroutines.runBlocking
import org.valhallaos.launcher.model.OcStage
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.OcGate
import org.valhallaos.launcher.supervisor.StubSupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure JVM tests for the OC gates and the stub's default-deny validation. */
class SupervisorStubTest {

    @Test
    fun stockStageNeedsNoGate() {
        assertNull(
            OcGate.denialReason(
                stage = OcStage.OC0_STOCK,
                explicitOptIn = false,
                batteryPercent = null,
                charging = null,
                temperatureC = null,
            ),
        )
    }

    @Test
    fun ocRequiresOptInChargingBatteryAndValidSensor() {
        val base = { optIn: Boolean, battery: Int?, charging: Boolean?, temp: Float? ->
            OcGate.denialReason(OcStage.OC4_MAX, optIn, battery, charging, temp)
        }
        assertNotNull(base(false, 80, true, 55f)) // no opt-in
        assertNotNull(base(true, 80, false, 55f)) // not charging
        assertNotNull(base(true, 39, true, 55f)) // battery below 40%
        assertNotNull(base(true, 80, true, null)) // invalid sensor
        assertNotNull(base(true, 80, true, 71f)) // too hot to start
        assertNull(base(true, 40, true, 70f)) // exactly at the gates: allowed
    }

    @Test
    fun stubDeniesBlankPackageAndUnknownRefresh() = runBlocking {
        val stub = StubSupervisorClient()
        assertTrue(
            stub.request(
                SupervisorRequest.ApplyProfile("", PowerProfile.ECO, 60),
            ) is SupervisorResult.Denied,
        )
        assertTrue(
            stub.request(
                SupervisorRequest.ApplyProfile("com.example.game", PowerProfile.ECO, 75),
            ) is SupervisorResult.Denied,
        )
    }

    @Test
    fun stubAcceptsOcOnlyWithOptInAndLabelsStateSimulated() = runBlocking {
        val stub = StubSupervisorClient()
        assertTrue(
            stub.request(
                SupervisorRequest.RequestOcStage("com.example.game", OcStage.OC2, explicitOptIn = false),
            ) is SupervisorResult.Denied,
        )
        val accepted = stub.request(
            SupervisorRequest.RequestOcStage("com.example.game", OcStage.OC2, explicitOptIn = true),
        )
        assertTrue(accepted is SupervisorResult.Accepted)
        val state = (accepted as SupervisorResult.Accepted).state
        assertEquals(OcStage.OC2, state.activeOcStage)
        assertEquals(PowerProfile.OVERCLOCK, state.activeProfile)
        assertTrue(state.simulated)
    }

    @Test
    fun leavingOcProfileRestoresStockStage() = runBlocking {
        val stub = StubSupervisorClient()
        stub.request(
            SupervisorRequest.RequestOcStage("com.example.game", OcStage.OC3, explicitOptIn = true),
        )
        val result = stub.request(
            SupervisorRequest.ApplyProfile("com.example.game", PowerProfile.BALANCED, 60),
        )
        val state = (result as SupervisorResult.Accepted).state
        assertEquals(OcStage.OC0_STOCK, state.activeOcStage)
    }
}
