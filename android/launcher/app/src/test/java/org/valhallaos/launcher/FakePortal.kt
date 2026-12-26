package org.valhallaos.launcher

import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import org.valhallaos.launcher.supervisor.valhallad
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Valhalla OS in miniature: the real valhallad (built from supervisor/) on a
 * copy of the Portal's nodes. Point VALHALLAD at the binary; without it these
 * tests are skipped.
 */
class FakePortal : ExternalResource() {
    private val root: File = Files.createTempDirectory("portal").toFile()
    private val socket = File(root, "s")
    private val original = valhallad
    private var process: Process? = null

    val gpuMhz get() = node("sys/class/kgsl/kgsl-3d0/max_clock_mhz")
    val cpuKhz get() = node("sys/devices/system/cpu/cpufreq/policy7/scaling_max_freq")

    override fun before() {
        val binary = System.getenv("VALHALLAD")
        assumeTrue("VALHALLAD não definido", binary != null)
        mapOf(
            "sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq" to "2016000",
            "sys/devices/system/cpu/cpufreq/policy3/scaling_max_freq" to "2803200",
            "sys/devices/system/cpu/cpufreq/policy7/scaling_max_freq" to "3187200",
            "sys/class/kgsl/kgsl-3d0/freq_table_mhz" to "719 680 615 550 475 401 348 295 220",
            "sys/class/kgsl/kgsl-3d0/max_clock_mhz" to "719",
            "sys/class/thermal/thermal_zone0/type" to "cpu-1-9",
            "sys/class/thermal/thermal_zone0/temp" to "41000",
            "sys/class/thermal/thermal_zone1/type" to "gpuss-0",
            "sys/class/thermal/thermal_zone1/temp" to "40000",
            "sys/class/thermal/cooling_device0/type" to "pwm-fan",
            "sys/class/thermal/cooling_device0/max_state" to "8",
            "sys/class/thermal/cooling_device0/cur_state" to "0",
            "sys/class/power_supply/battery/status" to "Discharging",
        ).forEach(::set)
        battery(80)
        val uid = ProcessBuilder("id", "-u").start().inputStream.bufferedReader().readText().trim()
        File(root, "packages").writeText("org.valhallaos.launcher $uid 0\n")
        process = ProcessBuilder(
            binary, "--root", "$root", "--data", "$root", "--packages", "$root/packages", "--socket", "$socket",
        ).redirectError(File("/dev/null")).start()
        for (i in 1..100) if (!socket.exists()) Thread.sleep(20)
        valhallad = ::ask
        val packages = InstrumentationRegistry.getInstrumentation().targetContext.packageManager
        (shadowOf(packages) as ShadowPackageManager).setSystemFeature(SUPERVISOR_FEATURE, true)
    }

    override fun after() {
        stopDaemon()
        valhallad = original
        root.deleteRecursively()
    }

    fun battery(percent: Int) = set("sys/class/power_supply/battery/capacity", "$percent")

    fun stopDaemon() {
        process?.destroyForcibly()?.waitFor(5, TimeUnit.SECONDS)
        socket.delete()
    }

    private fun set(path: String, value: String) =
        File(root, path).apply { parentFile!!.mkdirs() }.writeText("$value\n")

    private fun node(path: String) = File(root, path).readText().trim()

    /** android.net.LocalSocket does not exist on the JVM; the bytes are the same. */
    private fun ask(line: String): String {
        val client = ProcessBuilder(
            "python3", "-c",
            "import socket,sys\ns=socket.socket(socket.AF_UNIX);s.connect(sys.argv[1])\n" +
                "s.sendall(sys.argv[2].encode()+b'\\n');print(s.makefile().readline(),end='')",
            "$socket", line,
        ).redirectError(File("/dev/null")).start()
        return client.inputStream.bufferedReader().readLine() ?: throw IOException("sem resposta")
    }
}
