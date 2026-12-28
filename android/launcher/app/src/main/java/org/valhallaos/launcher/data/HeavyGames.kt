package org.valhallaos.launcher.data

import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

/**
 * What asks everything of this chip: Switch and Wii U games, and the native
 * ports of them. These open in Ultra and with the memory cleaned, unless the
 * person chose another mode for that game.
 */
object HeavyGames {
    private val SYSTEMS = setOf("switch", "wiiu")

    /** Ports are one app each, or one app that holds several games (Cherry Native). */
    fun isPort(packageName: String?): Boolean =
        packageName != null && (packageName.startsWith("dev.nxnative.") || "recomp" in packageName)

    fun isHeavy(item: LibraryItem): Boolean = item.system in SYSTEMS || isPort(item.packageName)

    /**
     * The mode [item] opens in when none was chosen; null follows the console.
     * Always 120 Hz: at 60 a finished frame waits 53-60 ms for the screen instead
     * of 11 (Mario Odyssey, 28/12/2026), and the screen does not go back to 120
     * while a game runs at a steady 60.
     */
    fun modeFor(item: LibraryItem): PowerChoice? =
        if (!isHeavy(item)) null else PowerChoice(PowerProfile.ULTRA, PowerProfile.ULTRA.defaultRefreshHz)
}
