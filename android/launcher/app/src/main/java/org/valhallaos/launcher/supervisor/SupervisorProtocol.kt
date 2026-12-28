package org.valhallaos.launcher.supervisor

import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

/**
 * Everything the launcher can ask of `valhallad` (supervisor/ in this
 * repository), the only privileged piece of Valhalla OS.
 *
 * It is a closed list: no shell command, path, voltage or free frequency can
 * even be expressed. The daemon checks who is asking (UID given by the
 * kernel, plus SELinux) and validates every request again.
 */
sealed interface SupervisorRequest {
    data object Status : SupervisorRequest

    /** Mode of the whole console; survives a reboot. Never Ultra. */
    data class SetGlobal(val choice: PowerChoice) : SupervisorRequest

    /**
     * Mode of one game, until [EndGame] or a reboot. [ultraConfirmed]: the
     * person accepted the overclock for this very game. Battery and heat are
     * checked by the daemon every time the game opens.
     */
    data class StartGame(
        val id: String,
        val choice: PowerChoice,
        val ultraConfirmed: Boolean = false,
    ) : SupervisorRequest

    data object EndGame : SupervisorRequest

    /**
     * The fan's own curve for the whole console, "40:20,60:50"; empty follows
     * the energy mode. The daemon never goes below the stock curve.
     */
    data class SetFanCurve(val curve: String) : SupervisorRequest
}

sealed interface SupervisorResult {
    data class Accepted(val state: SupervisorState) : SupervisorResult
    data class Denied(val reason: String) : SupervisorResult
}

/** What is in effect now, read back from the kernel by the daemon. */
data class SupervisorState(
    val global: PowerChoice = PowerChoice(PowerProfile.BALANCED, 60),
    val inGame: Boolean = false,
    /** The mode running now; heat or battery may make it lower than asked. */
    val active: PowerChoice = global,
    /** The kernel and Android confirmed every value. */
    val verified: Boolean = false,
    /** The kernel is holding the clocks below the mode's ceiling (heat). */
    val limited: Boolean = false,
    /** Why the active mode is not the requested one, in plain words. */
    val note: String = "",
    val cpuMhz: Int? = null,
    val gpuMhz: Int? = null,
    val fanLevel: Int? = null,
    /** Empty: the fan follows the energy mode. */
    val fanCurve: String = "",
    val batteryPercent: Int? = null,
    val temperatureC: Int? = null,
    /** The kernel has the step that Ultra uses. */
    val ultraAvailable: Boolean = true,
    val cpuNowMhz: Int? = null,
    val gpuNowMhz: Int? = null,
    /** What teto.sh is slowing down until it cools: "processador", "GPU" or both; empty for none. */
    val cooling: String = "",
) {
    /** "Ultra Performance · esfriando" while heat holds it back, so a drop in FPS has a reason. */
    val modeLabel get() = active.mode.label + if (limited) " · esfriando" else ""
}

/** Entry gates for Ultra, mirroring config/profiles.json. */
object UltraGate {
    const val MIN_BATTERY_PERCENT = 40
    const val MAX_START_TEMP_C = 70

    /** Returns a denial reason, or null when the request may proceed. */
    fun denialReason(confirmed: Boolean, batteryPercent: Int?, temperatureC: Int?): String? = when {
        !confirmed -> "Ultra precisa ser confirmado para este jogo."
        batteryPercent == null || batteryPercent < MIN_BATTERY_PERCENT ->
            "Ultra exige bateria ≥ $MIN_BATTERY_PERCENT%."
        temperatureC == null -> "Sensor de temperatura inválido: Ultra bloqueado."
        temperatureC > MAX_START_TEMP_C -> "Acima de $MAX_START_TEMP_C °C: aguarde o resfriamento."
        else -> null
    }
}
