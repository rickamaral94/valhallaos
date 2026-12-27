package org.valhallaos.launcher.supervisor

import java.io.File
import java.io.IOException

/**
 * The same numbers without the Valhalla service, for AYN's own firmware: read
 * straight from the kernel, never written. What this system hides is null.
 */
class DeviceMeters(private val sys: File = File("/sys")) {

    private val gpu = File(sys, "class/kgsl/kgsl-3d0")
    private val prime = File(sys, "devices/system/cpu/cpu7/cpufreq/scaling_cur_freq")
    private val screens by lazy { (0..3).map { File(sys, "class/drm/sde-crtc-$it/measured_fps") }.filter { it.exists() } }
    private val cpuZones by lazy {
        File(sys, "class/thermal").listFiles().orEmpty()
            .filter { text(File(it, "type"))?.matches(CPU_ZONE) == true }.map { File(it, "temp") }
    }

    fun read(): Meters? = Meters(
        fps = screens.mapNotNull { text(it)?.let(::fps) }.maxOrNull(),
        cpuMhz = number(prime)?.div(1_000)?.toInt()?.takeIf { it in 1..5_000 },
        gpuMhz = number(File(gpu, "gpuclk"))?.div(1_000_000)?.toInt()?.takeIf { it in 1..2_000 },
        gpuBusy = number(File(gpu, "gpu_busy_percentage"))?.toInt()?.takeIf { it in 0..100 },
        cpuC = cpuZones.mapNotNull(::celsius).maxOrNull(),
        gpuC = celsius(File(gpu, "temp")),
    ).takeIf { it != Meters() }

    /** "fps: 47.9 duration:1000000 frame_count:48" */
    private fun fps(line: String) =
        line.substringAfter("fps:", "").trim().substringBefore(' ').toDoubleOrNull()?.takeIf { it in 0.0..500.0 }

    private fun celsius(file: File) = number(file)?.div(1_000)?.toInt()?.takeIf { it in 1..150 }

    private fun number(file: File) = text(file)?.substringBefore(' ')?.toLongOrNull()

    private fun text(file: File): String? = try {
        file.readText().trim()
    } catch (e: IOException) {
        null
    }

    private companion object {
        val CPU_ZONE = Regex("cpu(ss)?-\\d.*")
    }
}
