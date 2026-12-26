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

/** Power profiles, same ids/labels as config/profiles.json. */
enum class PowerProfile(val id: String, val label: String, val defaultRefreshHz: Int) {
    ECO("eco", "Eco", 60),
    BALANCED("balanced", "Balanceado", 60),
    PERFORMANCE("performance", "Performance", 90),
    OVERCLOCK("overclock", "Overclock", 90),
}

/**
 * Overclock stages from config/profiles.json (Snapdragon 8 Gen 2 / Adreno
 * 740). CPU prime + GPU only, stock voltage (no overvolt in v1). These are
 * ceilings the supervisor may grant; the launcher only *requests* a stage.
 */
enum class OcStage(
    val id: String,
    val label: String,
    val cpuPrimeMhz: Int,
    val gpuMhz: Int,
) {
    OC0_STOCK("oc0-stock", "Stock", 3_200, 680),
    OC1("oc1", "OC1", 3_240, 692),
    OC2("oc2", "OC2", 3_280, 704),
    OC3("oc3", "OC3", 3_320, 712),
    OC4_MAX("oc4-max", "OC4 máximo candidato", 3_360, 719),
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
