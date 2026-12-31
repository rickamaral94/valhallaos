package org.valhallaos.launcher.data

import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

/**
 * What asks everything of this chip: Switch, Wii U and PS3 games, and the native
 * ports of them. These open in Ultra and with the memory cleaned, unless the
 * person chose another mode for that game. PS3 stops at Performance: the
 * processor holds it back, and Ultra's graphics and memory gave UFC 3 nothing.
 */
object HeavyGames {
    private val SYSTEMS = setOf("switch", "wiiu", "ps3")

    /** Ports are one app each, or one app that holds several games (Cherry Native). */
    fun isPort(packageName: String?): Boolean =
        packageName != null && (packageName.startsWith("dev.nxnative.") || "recomp" in packageName)

    /** Apps that hold several ports and offer each game by itself. */
    fun holdsGames(packageName: String?): Boolean = packageName?.startsWith("dev.nxnative.") == true

    fun isHeavy(item: LibraryItem): Boolean = item.system in SYSTEMS || isPort(item.packageName)

    /** What each one needs, measured on the Odin 2 Portal on 28 and 29/12/2026: the least that keeps its speed. */
    private class Ready(val cpu: CpuPlan, val mode: PowerProfile, vararg names: String) {
        val names = names.map { Regex(it, RegexOption.IGNORE_CASE) }
    }

    private val READY = listOf(
        Ready(CpuPlan.STEADY, PowerProfile.ULTRA, "link.?s awakening"),
        Ready(CpuPlan.SAVER, PowerProfile.ULTRA, "breath of the wild", "tears of the kingdom", "^com\\.(botw|totk)recomp", "^dev\\.nxnative\\.android\\.peanuts$"),
        Ready(CpuPlan.BOOST, PowerProfile.ULTRA, "red dead redemption(?! *(2|ii))"),
        Ready(CpuPlan.NORMAL, PowerProfile.BALANCED, "mario (bros\\.? )?wonder"),
    )

    private fun ready(item: LibraryItem): Ready? = if (!isHeavy(item)) null else READY.firstOrNull { ready ->
        ready.names.any { it.containsMatchIn(item.packageName ?: item.title) }
    }

    /** The processor's plan for [item] when the person chose none. */
    fun cpuFor(item: LibraryItem): CpuPlan = ready(item)?.cpu ?: CpuPlan.NORMAL

    /**
     * The mode [item] opens in when none was chosen; null follows the console.
     * Always 120 Hz: at 60 a finished frame waits 53-60 ms for the screen instead
     * of 11 (Mario Odyssey, 28/12/2026), and the screen does not go back to 120
     * while a game runs at a steady 60.
     */
    fun modeFor(item: LibraryItem): PowerChoice? =
        if (!isHeavy(item)) null else PowerChoice(ready(item)?.mode ?: if (item.system == "ps3") PowerProfile.PERFORMANCE else PowerProfile.ULTRA, PowerProfile.ULTRA.defaultRefreshHz)
}
