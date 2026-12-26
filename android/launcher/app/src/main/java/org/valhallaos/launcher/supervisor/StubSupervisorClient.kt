package org.valhallaos.launcher.supervisor

import org.valhallaos.launcher.model.PowerProfile

/**
 * Safe in-memory stub: validates requests exactly like the real supervisor
 * is specified to, updates a simulated state, and executes NOTHING.
 *
 * It never touches root, shell, sysfs, frequencies, fan or voltage — there
 * is deliberately no code path here that could. Its job is to let the UI be
 * built and gamepad-tested before the privileged component exists, and to
 * make denial reasons (Ultra gates etc.) visible during development.
 */
class StubSupervisorClient(
    initialState: SupervisorState = SupervisorState(
        activeProfile = PowerProfile.BALANCED,
        refreshHz = 60,
        // Simulated readings, labelled MOCK in the UI. Chosen so the Ultra gate
        // can pass in the demo path (charging, battery ≥ 40%, temp ≤ 70 °C).
        batteryPercent = 80,
        charging = true,
        temperatureC = 55f,
        simulated = true,
    ),
) : SupervisorClient {

    override val isSimulated: Boolean = true

    private var state: SupervisorState = initialState

    override suspend fun request(request: SupervisorRequest): SupervisorResult =
        when (request) {
            is SupervisorRequest.QueryState -> SupervisorResult.Accepted(state)

            is SupervisorRequest.ApplyProfile -> {
                val denial = when {
                    request.packageName.isBlank() ->
                        "Pacote vazio: pedido negado (default-deny)."
                    request.refreshHz !in request.profile.refreshHzOptions ->
                        "${request.refreshHz} Hz não existe no modo ${request.profile.label}."
                    request.profile == PowerProfile.ULTRA -> UltraGate.denialReason(
                        optIn = request.ultraOptIn,
                        batteryPercent = state.batteryPercent,
                        charging = state.charging,
                        temperatureC = state.temperatureC,
                    )
                    else -> null
                }
                if (denial != null) {
                    SupervisorResult.Denied(denial)
                } else {
                    state = state.copy(
                        activeProfile = request.profile,
                        refreshHz = request.refreshHz,
                    )
                    SupervisorResult.Accepted(state)
                }
            }

            is SupervisorRequest.ReleaseSession -> {
                if (request.packageName.isBlank()) {
                    SupervisorResult.Denied("Pacote vazio: pedido negado (default-deny).")
                } else {
                    state = state.copy(
                        activeProfile = PowerProfile.BALANCED,
                        refreshHz = 60,
                    )
                    SupervisorResult.Accepted(state)
                }
            }
        }
}
