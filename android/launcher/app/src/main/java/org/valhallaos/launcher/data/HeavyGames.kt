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

    /** The mode [item] opens in when none was chosen; null follows the console. The screen keeps its own rate. */
    fun modeFor(item: LibraryItem, consoleHz: Int?): PowerChoice? =
        if (!isHeavy(item)) null else PowerProfile.ULTRA.let { PowerChoice(it, it.refreshOrDefault(consoleHz ?: it.defaultRefreshHz)) }
}
