package org.valhallaos.launcher.supervisor

import android.content.Context
import org.valhallaos.launcher.model.PowerProfile

interface SupervisorClient {
    /** True when nothing changes on the device (not running on Valhalla OS). */
    val isSimulated: Boolean

    /** AYN's original firmware, through the Ponte: its modes, not our ceilings. */
    val isVendor: Boolean get() = false

    /** On AYN's firmware, whether stock/scripts/teto.sh is giving each mode its own ceiling. */
    val hasCeilings: Boolean get() = !isVendor

    /** The GPU's fastest step in this kernel, which only Ultra reaches. */
    val gpuTopMhz: Int get() = PowerProfile.ULTRA.gpuMaxMhz

    /** See [SupervisorState.cooling]; cheap enough to ask every second. */
    fun cooling(): String = ""

    /** Reads without applying anything. */
    suspend fun observe(): SupervisorResult = request(SupervisorRequest.Status)

    suspend fun request(request: SupervisorRequest): SupervisorResult
}

/** Declared by the ROM together with the daemon (org.valhallaos.supervisor.xml). */
const val SUPERVISOR_FEATURE = "org.valhallaos.supervisor"

/**
 * On Valhalla OS always the real daemon: if it fails the person sees an
 * error, never a simulation that looks like success.
 */
fun supervisorFor(context: Context): SupervisorClient =
    if (context.packageManager.hasSystemFeature(SUPERVISOR_FEATURE)) {
        OsSupervisorClient(refreshRate = RefreshRate(context.contentResolver)::apply)
    } else {
        AynSupervisorClient.of(context) ?: StubSupervisorClient()
    }
