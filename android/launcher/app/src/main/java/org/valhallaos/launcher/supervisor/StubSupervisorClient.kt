package org.valhallaos.launcher.supervisor

import org.valhallaos.launcher.model.OcStage
import org.valhallaos.launcher.model.PowerProfile

/**
 * Safe in-memory stub: validates requests exactly like the real supervisor
 * is specified to, updates a simulated state, and executes NOTHING.
 *
 * It never touches root, shell, sysfs, frequencies, fan or voltage — there
 * is deliberately no code path here that could. Its job is to let the UI be
 * built and gamepad-tested before the privileged component exists, and to
 * make denial reasons (OC gates etc.) visible during development.
 */
class StubSupervisorClient(
    initialState: SupervisorState = SupervisorState(
        activeProfile = PowerProfile.BALANCED,
        activeOcStage = OcStage.OC0_STOCK,
        refreshHz = 60,
        // Simulated readings, labelled MOCK in the UI. Chosen so the OC gate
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
                if (request.packageName.isBlank()) {
                    SupervisorResult.Denied("Pacote vazio: pedido negado (default-deny).")
                } else if (request.refreshHz !in ALLOWED_REFRESH_HZ) {
                    SupervisorResult.Denied(
                        "Refresh ${request.refreshHz} Hz fora da allowlist $ALLOWED_REFRESH_HZ.",
                    )
                } else {
                    state = state.copy(
                        activeProfile = request.profile,
                        refreshHz = request.refreshHz,
                        // Leaving the OC profile always drops back to stock.
                        activeOcStage = if (request.profile == PowerProfile.OVERCLOCK) {
                            state.activeOcStage
                        } else {
                            OcStage.OC0_STOCK
                        },
                    )
                    SupervisorResult.Accepted(state)
                }
            }

            is SupervisorRequest.RequestOcStage -> {
                val denial = when {
                    request.packageName.isBlank() ->
                        "Pacote vazio: pedido negado (default-deny)."
                    else -> OcGate.denialReason(
                        stage = request.stage,
                        explicitOptIn = request.explicitOptIn,
                        batteryPercent = state.batteryPercent,
                        charging = state.charging,
                        temperatureC = state.temperatureC,
                    )
                }
                if (denial != null) {
                    SupervisorResult.Denied(denial)
                } else {
                    state = state.copy(
                        activeProfile = if (request.stage == OcStage.OC0_STOCK) {
                            PowerProfile.PERFORMANCE
                        } else {
                            PowerProfile.OVERCLOCK
                        },
                        activeOcStage = request.stage,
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
                        activeOcStage = OcStage.OC0_STOCK,
                        refreshHz = 60,
                    )
                    SupervisorResult.Accepted(state)
                }
            }
        }

    companion object {
        /** Refresh rates from config/profiles.json; anything else is denied. */
        val ALLOWED_REFRESH_HZ: Set<Int> = setOf(40, 45, 60, 90, 120)
    }
}
