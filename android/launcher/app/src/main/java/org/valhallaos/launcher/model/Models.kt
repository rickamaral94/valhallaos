package org.valhallaos.launcher.model

/**
 * Domain model for the Valhalla Launcher skeleton.
 *
 * Values mirror the project's existing configuration (config/profiles.json,
 * config/apps.json, config/presets.json) but are duplicated here on purpose:
 * the launcher must not read or mutate those files at runtime. When the real
 * ValhallaSettings/supervisor lands, this model is fed by that service instead
 * of [org.valhallaos.launcher.data.SampleLibrary].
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

enum class LibraryKind { PORT, EMULATOR, ANDROID_GAME }

/** Verified/candidate seal, as in config/presets.json. Never a gain promise. */
enum class PresetStatus(val label: String) {
    VERIFIED("✓ verificado"),
    CANDIDATE("◐ candidato"),
    NONE("sem preset"),
}

data class GameEntry(
    val id: String,
    val title: String,
    /** Null when unknown/not installed yet; the UI must handle it. */
    val packageName: String?,
    val kind: LibraryKind,
    val profile: PowerProfile,
    val refreshHz: Int,
    val turnipLabel: String?,
    val presetStatus: PresetStatus = PresetStatus.NONE,
    val lastPlayedLabel: String? = null,
    val notes: String? = null,
)

data class AppEntry(
    val id: String,
    val label: String,
    /** Package hint from config/apps.json; may not exist on the device. */
    val packageName: String?,
    val profile: PowerProfile,
    val refreshHz: Int,
    val notes: String? = null,
)

data class AppCategory(
    val id: String,
    val label: String,
    val description: String,
    val apps: List<AppEntry>,
)

/** An app actually installed on the device, resolved via PackageManager. */
data class InstalledApp(
    val label: String,
    val packageName: String,
)
