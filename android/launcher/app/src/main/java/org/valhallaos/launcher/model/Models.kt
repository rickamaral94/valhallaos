package org.valhallaos.launcher.model

/**
 * Domain model for the Valhalla Launcher.
 *
 * Values mirror the project's existing configuration (config/profiles.json,
 * config/apps.json, config/presets.json) but are duplicated here on purpose:
 * the launcher must not read or mutate those files at runtime.
 */

/**
 * The four power modes, same ids/labels/ceilings as config/profiles.json.
 * PERFORMANCE is the chip's stock maximum; ULTRA only raises the GPU, to 692 MHz:
 * the last step that works on the Portal, 700 and up collapse (docs/odin2portal/ultra-719.md). These
 * are ceilings the supervisor may grant; the launcher only *requests* a mode.
 */
enum class PowerProfile(
    val id: String,
    val label: String,
    val description: String,
    val cpuPrimeMaxKhz: Int,
    val gpuMaxMhz: Int,
    val defaultRefreshHz: Int,
    val refreshHzOptions: Set<Int>,
) {
    ECO("eco", "Econômico", "Bateria e silêncio", 1_977_600, 401, 60, setOf(60)),
    BALANCED("balanced", "Balanceado", "Padrão do dia a dia", 2_726_400, 550, 60, setOf(60, 90, 120)),
    PERFORMANCE(
        "performance", "Performance", "Topo original do chip",
        3_187_200, 680, 120, setOf(60, 90, 120),
    ),
    ULTRA(
        "ultra", "Ultra Performance", "Performance com GPU em overclock",
        3_187_200, 692, 120, setOf(60, 90, 120),
    ),
    ;

    /** [hz] when this mode offers it, otherwise the mode's default. */
    fun refreshOrDefault(hz: Int): Int = if (hz in refreshHzOptions) hz else defaultRefreshHz

    companion object {
        fun byId(id: String): PowerProfile? = entries.firstOrNull { it.id == id }
    }
}

/** AYN's own fan modes, by the value of its `fan_mode` setting. */
enum class VendorFan(val value: Int, val label: String) {
    QUIET(1, "Silenciosa"), SMART(4, "Inteligente"), SPORT(5, "Esporte"),
    ;

    companion object {
        fun byId(id: String): VendorFan? = entries.firstOrNull { it.value.toString() == id }
    }
}

/** What each mode really does on AYN's firmware, where no ceiling is ours to set. */
val PowerProfile.vendorDescription: String
    get() = when (this) {
        PowerProfile.ECO -> "Para jogos leves: ventoinha silenciosa e 60 Hz"
        PowerProfile.BALANCED -> "Para o dia a dia: ventoinha inteligente"
        PowerProfile.PERFORMANCE -> "Para jogos pesados: toda a velocidade do chip, quando precisar"
        PowerProfile.ULTRA -> "Velocidade máxima da GPU; a ventoinha sobe com o calor"
    }

/** A mode and a screen refresh rate, for the console or for one game. */
data class PowerChoice(val mode: PowerProfile, val refreshHz: Int) {
    val label: String get() = "${mode.label} · $refreshHz Hz"

    fun save(): String = "${mode.id}:$refreshHz"

    companion object {
        /** Null for anything this version does not offer. */
        fun parse(text: String): PowerChoice? {
            val mode = PowerProfile.byId(text.substringBefore(':')) ?: return null
            val hz = text.substringAfter(':').toIntOrNull()?.takeIf { it in mode.refreshHzOptions } ?: return null
            return PowerChoice(mode, hz)
        }
    }
}

/** One game or app in the launcher: an installed package or a ROM file. */
data class LibraryItem(
    val id: String,
    val title: String,
    val isGame: Boolean,
    /** Installed Android app; null for ROMs. */
    val packageName: String? = null,
    /** One game inside [packageName], when the app holds several and offers each one. */
    val shortcut: String? = null,
    /** Console id from RomSystems; null for Android apps. */
    val system: String? = null,
    /** Content URI of the ROM file. */
    val uri: String? = null,
    /** Content URI of a picture; null falls back to icon or title. */
    val cover: String? = null,
    /** Optional local landscape artwork, independent of the portrait cover. */
    val panorama: String? = null,
)

/** Verified/candidate seal, as in config/presets.json. Never a gain promise. */
enum class PresetStatus(val label: String) {
    VERIFIED("✓ verificado"),
    CANDIDATE("◐ candidato"),
    NONE("sem preset"),
}
