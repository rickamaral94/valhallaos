package org.valhallaos.launcher.supervisor

import org.valhallaos.launcher.model.PowerProfile

/**
 * Used when the launcher runs as a normal app on another ROM: validates like
 * the daemon, remembers the choice in memory and changes NOTHING.
 */
class StubSupervisorClient(
    private var state: SupervisorState = SupervisorState(batteryPercent = 80, temperatureC = 55),
) : SupervisorClient {

    override val isSimulated: Boolean = true

    override suspend fun request(request: SupervisorRequest): SupervisorResult {
        when (request) {
            SupervisorRequest.Status -> Unit
            is SupervisorRequest.SetFanCurve -> state = state.copy(fanCurve = request.curve)
            SupervisorRequest.EndGame -> state = state.copy(inGame = false, active = state.global)
            is SupervisorRequest.SetGlobal -> {
                val (mode, hz) = request.choice
                if (mode == PowerProfile.ULTRA) return denied("Ultra só pode ser usado por jogo")
                if (hz !in mode.refreshHzOptions) return denied("$hz Hz não existe neste modo")
                state = state.copy(global = request.choice, active = if (state.inGame) state.active else request.choice)
            }
            is SupervisorRequest.StartGame -> {
                val (mode, hz) = request.choice
                if (request.id.isBlank()) return denied("jogo inválido")
                if (hz !in mode.refreshHzOptions) return denied("$hz Hz não existe neste modo")
                val refused = if (mode == PowerProfile.ULTRA) {
                    UltraGate.denialReason(request.ultraConfirmed, state.batteryPercent, state.temperatureC)
                } else {
                    null
                }
                // Like the daemon: the game still opens, one mode below.
                val active = if (refused == null) mode else PowerProfile.PERFORMANCE
                state = state.copy(inGame = true, active = request.choice.copy(mode = active), note = refused.orEmpty())
            }
        }
        return SupervisorResult.Accepted(state)
    }

    private fun denied(reason: String) = SupervisorResult.Denied(reason)
}
