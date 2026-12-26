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
 * PERFORMANCE is the chip's stock maximum; ULTRA only raises the GPU. These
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
        3_187_200, 680, 120, setOf(60, 90, 120, 144, 165),
    ),
    ULTRA(
        "ultra", "Ultra Performance", "Performance com GPU em overclock",
        3_187_200, 719, 120, setOf(60, 90, 120, 144, 165),
    ),
    ;

    /** [hz] when this mode offers it, otherwise the mode's default. */
    fun refreshOrDefault(hz: Int): Int = if (hz in refreshHzOptions) hz else defaultRefreshHz
}

/** One game or app in the launcher: an installed package or a ROM file. */
data class LibraryItem(
    val id: String,
    val title: String,
    val isGame: Boolean,
    /** Installed Android app; null for ROMs. */
    val packageName: String? = null,
    /** Console id from RomSystems; null for Android apps. */
    val system: String? = null,
    /** Content URI of the ROM file. */
    val uri: String? = null,
    /** Content URI of a picture; null falls back to icon or title. */
    val cover: String? = null,
)

/** Verified/candidate seal, as in config/presets.json. Never a gain promise. */
enum class PresetStatus(val label: String) {
    VERIFIED("✓ verificado"),
    CANDIDATE("◐ candidato"),
    NONE("sem preset"),
}
