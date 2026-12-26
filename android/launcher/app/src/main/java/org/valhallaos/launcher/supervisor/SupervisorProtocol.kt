package org.valhallaos.launcher.supervisor

import org.valhallaos.launcher.model.PowerProfile

/**
 * Wire contract between the launcher (unprivileged) and the future
 * `valhalla-supervisor` (the single privileged component, see
 * docs/root-controlado.md).
 *
 * Security shape, by construction:
 * - Closed allowlist: [SupervisorRequest] is a sealed type with only the
 *   operations below. There is no shell command, no sysfs path, no voltage
 *   field and no arbitrary frequency anywhere in the protocol, so a
 *   compromised or buggy launcher cannot even *express* those requests.
 * - Default deny: anything not matching a request type is rejected, and
 *   every request is validated again supervisor-side (the stub here only
 *   mirrors that validation for UI feedback).
 * - Per-game scope: mode grants name a package and expire when the
 *   game exits or the device reboots; a game never receives `su` directly.
 *
 * Real transport (future, not in this skeleton): a bound service / AIDL
 * interface in the supervisor app, guarded by a signature-level permission
 * (e.g. `org.valhallaos.permission.SUPERVISOR`) plus a calling-UID check, with
 * an audit log entry per grant. This file is the contract that AIDL would
 * carry; [SupervisorClient] is the launcher-side seam.
 */
sealed interface SupervisorRequest {

    /**
     * Apply a power mode (and refresh) for one package's session.
     * [ultraOptIn] only matters for [PowerProfile.ULTRA] and must be a fresh
     * per-game user confirmation, never a stored default.
     */
    data class ApplyProfile(
        val packageName: String,
        val profile: PowerProfile,
        val refreshHz: Int,
        val ultraOptIn: Boolean = false,
    ) : SupervisorRequest

    /** End a session grant early; supervisor restores the global profile. */
    data class ReleaseSession(val packageName: String) : SupervisorRequest

    /** Read-only telemetry snapshot for the status bar / detail screen. */
    data object QueryState : SupervisorRequest
}

sealed interface SupervisorResult {
    data class Accepted(val state: SupervisorState) : SupervisorResult
    data class Denied(val reason: String) : SupervisorResult
}

/**
 * Snapshot the supervisor reports back. [simulated] is true for the stub so
 * the UI can label mock values instead of presenting them as real telemetry.
 */
data class SupervisorState(
    val activeProfile: PowerProfile = PowerProfile.BALANCED,
    val refreshHz: Int = 60,
    val batteryPercent: Int? = null,
    val charging: Boolean? = null,
    val temperatureC: Float? = null,
    val simulated: Boolean = true,
)

/**
 * Entry gates for Ultra, mirroring config/profiles.json. Pure function so it
 * is unit-testable without Android; the real supervisor checks again.
 */
object UltraGate {
    const val MIN_BATTERY_PERCENT = 40
    const val MAX_START_TEMP_C = 70f

    /** Returns a denial reason, or null when the request may proceed. */
    fun denialReason(
        optIn: Boolean,
        batteryPercent: Int?,
        charging: Boolean?,
        temperatureC: Float?,
    ): String? {
        if (!optIn) return "Ultra exige confirmação por jogo."
        if (charging != true) return "Ultra exige o aparelho carregando."
        if (batteryPercent == null || batteryPercent < MIN_BATTERY_PERCENT) {
            return "Ultra exige bateria ≥ $MIN_BATTERY_PERCENT%."
        }
        if (temperatureC == null) return "Sensor de temperatura inválido: Ultra bloqueado."
        if (temperatureC > MAX_START_TEMP_C) {
            return "Temperatura acima de ${MAX_START_TEMP_C.toInt()} °C: aguarde o resfriamento."
        }
        return null
    }
}
