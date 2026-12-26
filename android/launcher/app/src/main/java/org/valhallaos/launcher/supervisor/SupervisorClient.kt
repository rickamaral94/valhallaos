package org.valhallaos.launcher.supervisor

/**
 * Launcher-side seam to the supervisor. The UI depends only on this
 * interface; swapping [StubSupervisorClient] for a real Binder/AIDL client
 * must not require UI changes.
 */
interface SupervisorClient {
    /** True when answers are simulated (stub) and must be labelled as such. */
    val isSimulated: Boolean

    suspend fun request(request: SupervisorRequest): SupervisorResult
}
