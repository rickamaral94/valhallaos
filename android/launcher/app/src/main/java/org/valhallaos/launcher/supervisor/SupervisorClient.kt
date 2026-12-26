package org.valhallaos.launcher.supervisor

import android.content.Context

interface SupervisorClient {
    /** True when nothing changes on the device (not running on Valhalla OS). */
    val isSimulated: Boolean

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
        StubSupervisorClient()
    }
