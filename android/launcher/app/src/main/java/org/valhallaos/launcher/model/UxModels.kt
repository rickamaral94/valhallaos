package org.valhallaos.launcher.model

/** UX layer mirror of config/ux.json + tools/ux_plan.py. Pure logic, no I/O. */
enum class CompatibilitySeal(val label: String) {
    VERIFIED("✓ verificado"), CANDIDATE("◐ candidato"),
    UNKNOWN("sem selo"), BROKEN("precisa de fallback"),
}

fun compatibilitySeal(status: PresetStatus, evidenceMeasured: Boolean, crashes: Int): CompatibilitySeal = when {
    crashes >= 3 -> CompatibilitySeal.BROKEN
    status == PresetStatus.VERIFIED && evidenceMeasured -> CompatibilitySeal.VERIFIED
    status != PresetStatus.NONE -> CompatibilitySeal.CANDIDATE
    else -> CompatibilitySeal.UNKNOWN
}

/** Safe fallback order; never deletes a save, never overvolts. */
val FALLBACK_CHAIN = listOf("preset", "turnip_rollback", "resolution_80",
    "balanced_profile", "shader_cache_rebuild", "system_driver")

enum class SuspendState { RUNNING, SUSPENDED, CLOSED }
fun suspendAction(state: SuspendState, onlineAnticheat: Boolean): String = when {
    onlineAnticheat -> "close_normally_warn"
    state == SuspendState.SUSPENDED -> "ask_close_suspended_warn"
    else -> "freeze_and_backup_save"
}

enum class ControlLayout(val south: String, val east: String) {
    XBOX("A", "B"), SWITCH("B", "A"), POSITIONAL("sul", "leste"),
}
fun macroAllowed(steps: Int, durationMs: Int, onlineAnticheat: Boolean): Boolean =
    steps in 0..16 && durationMs in 0..3000 && !(onlineAnticheat && steps > 0)

data class HelpItem(val title: String, val action: String)
fun diagnose(tempC: Int, driverCrashes: Int, storageFreeGb: Int): List<HelpItem> {
    val out = mutableListOf<HelpItem>()
    if (tempC >= 82) out += HelpItem("Está quente demais", "Saia do modo Ultra e deixe esfriar.")
    if (driverCrashes > 0) out += HelpItem("O jogo fechou", "Volte ao driver anterior; seu save não é apagado.")
    if (storageFreeGb < 5) out += HelpItem("Pouco espaço", "Libere espaço ou mova jogos para o cartão SD.")
    return out.ifEmpty { listOf(HelpItem("Tudo certo", "Nada para ajustar. Bom jogo!")) }
}
