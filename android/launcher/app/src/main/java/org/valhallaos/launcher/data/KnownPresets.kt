package org.valhallaos.launcher.data

import org.valhallaos.launcher.model.PowerProfile

/** Measured starting points, mirroring config/presets.json. No gain promise. */
data class Preset(val profile: PowerProfile, val refreshHz: Int, val notes: String)

object KnownPresets {
    val byPackage = mapOf(
        "com.botwrecomp.android" to Preset(
            PowerProfile.PERFORMANCE, 120,
            "Medido no Odin: resolução interna 80% e limite de 40 fps.",
        ),
    )
}
