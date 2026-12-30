package org.valhallaos.launcher.game

import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.supervisor.Meters
import java.util.Locale

data class Battery(val percent: Int, val celsius: Double, val watts: Double?, val hoursLeft: Double? = null)

/** One line of text for the panel. What nobody measured is left out. */
fun hudText(mode: HudMode, meters: Meters?, battery: Battery?): String {
    fun Double.short() = String.format(Locale.ROOT, "%.1f", this)
    val parts = mutableListOf<String>()
    meters?.fps?.let { parts += "FPS ${it.short()}" }
    if (mode == HudMode.FULL && meters != null) {
        listOfNotNull(meters.gpuBusy?.let { "$it%" }, meters.gpuMhz?.let { "$it MHz" }, meters.gpuC?.let { "$it°" })
            .takeIf { it.isNotEmpty() }?.let { parts += "GPU " + it.joinToString(" ") }
        listOfNotNull(meters.cpuMhz?.let { "$it MHz" }, meters.cpuC?.let { "$it°" })
            .takeIf { it.isNotEmpty() }?.let { parts += "CPU " + it.joinToString(" ") }
        meters.fanLevel?.let { parts += "Vent. $it/8" }
    } else if (meters != null) {
        listOfNotNull(meters.cpuC, meters.gpuC).maxOrNull()?.let { parts += "$it°" }
    }
    battery?.let { b ->
        val details = if (mode == HudMode.FULL) " ${b.celsius.short()}°" + b.watts?.let { " ${it.short()} W" }.orEmpty() else ""
        parts += "Bat. ${b.percent}%$details"
    }
    return parts.joinToString("   ")
}
