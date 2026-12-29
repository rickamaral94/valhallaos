package org.valhallaos.launcher.supervisor

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.model.VendorFan
import java.io.File
import java.io.IOException

/** AYN's own three switches; null leaves one as it is. */
data class AynSettings(val mode: Int, val fan: Int, val hz: Int) {
    fun save() = "$mode:$fan:$hz"

    companion object {
        fun parse(text: String?): AynSettings? {
            val n = text.orEmpty().split(':').mapNotNull { it.toIntOrNull() }
            return if (n.size == 3) AynSettings(n[0], n[1], n[2]) else null
        }
    }
}

/**
 * On AYN's original firmware: the modes are carried out by AYN's own service,
 * asked through the small "Ponte" app (android/ponte). The settings are the
 * only truth, so what the person changes in AYN's menu shows up here too.
 *
 * @param exchange writes when given something, and always reads back.
 * @param ceiling the mode whose ceilings teto.sh has set, null when it is not running.
 * @param heat how many steps teto.sh took down, "processor GPU" ("1 0"); null or "0 0" when cool.
 * @param gpuTopMhz 680 on the original firmware, 692 with stock/gpu692.py.
 * @param gpuFloor kgsl's min_pwrlevel, the kernel's proof that a mode took effect.
 */
class AynSupervisorClient(
    private val exchange: (AynSettings?) -> AynSettings,
    private val prefs: SharedPreferences,
    private val gpuFloor: () -> Int?,
    private val meters: () -> Meters?,
    private val ceiling: () -> String? = { null },
    private val heat: () -> String? = { null },
    override val gpuTopMhz: Int = GPU_STOCK_MHZ,
) : SupervisorClient {

    override val isSimulated = false
    override val isVendor = true
    override val hasCeilings get() = ceiling() != null

    override fun cooling(): String {
        val mode = CEILINGS.entries.firstOrNull { it.value == ceiling() }?.key ?: return ""
        val (cpu, gpu) = held(mode)
        return listOfNotNull(
            "processador".takeIf { cpu < mode.cpuPrimeMaxKhz }, "GPU".takeIf { gpu < mode.gpuMaxMhz },
        ).joinToString(" e ")
    }

    /** The mode's ceilings with the heat steps of teto.sh: processor in kHz, GPU in MHz. */
    private fun held(mode: PowerProfile): Pair<Int, Int> {
        val steps = heat().orEmpty().split(' ').map { it.toIntOrNull() ?: 0 }
        val cpu = when (steps[0]) {
            0 -> mode.cpuPrimeMaxKhz
            1 -> if (mode.cpuPrimeMaxKhz > PowerProfile.BALANCED.cpuPrimeMaxKhz) PowerProfile.BALANCED.cpuPrimeMaxKhz else HALF_STEP_KHZ
            else -> PowerProfile.ECO.cpuPrimeMaxKhz
        }
        val gpu = if (steps.getOrElse(1) { 0 } == 0) mode else PowerProfile.BALANCED
        return minOf(mode.cpuPrimeMaxKhz, cpu) to minOf(mode.gpuMaxMhz, gpu.gpuMaxMhz)
    }

    override suspend fun observe() = request(SupervisorRequest.Status)

    override suspend fun request(request: SupervisorRequest): SupervisorResult = withContext(Dispatchers.IO) {
        try {
            SupervisorResult.Accepted(carryOut(request))
        } catch (e: IOException) {
            SupervisorResult.Denied(e.message ?: "a Ponte não respondeu")
        }
    }

    private suspend fun carryOut(request: SupervisorRequest): SupervisorState {
        val now = exchange(null)
        return when (request) {
            SupervisorRequest.Status -> state(now)
            is SupervisorRequest.SetGlobal -> {
                val wanted = settingsFor(request.choice)
                if (before() != null) { // a running game keeps its own mode
                    prefs.edit().putString(BEFORE, wanted.save()).apply()
                    state(now)
                } else {
                    apply(wanted)
                }
            }
            is SupervisorRequest.SetFanCurve -> {
                val fan = VendorFan.byId(request.curve) ?: throw IOException("ventoinha inválida")
                apply(now.copy(fan = fan.value))
            }
            is SupervisorRequest.StartGame -> {
                val wanted = settingsFor(request.choice)
                // From one game to the next, the console's own mode is still the older one.
                prefs.edit().putString(BEFORE, (before() ?: now).save()).putString(DURING, wanted.save()).commit()
                apply(wanted)
            }
            SupervisorRequest.EndGame -> {
                val before = before()
                val during = AynSettings.parse(prefs.getString(DURING, null))
                prefs.edit().remove(BEFORE).remove(DURING).commit()
                // The mode changed in AYN's menu during the game is the newer choice.
                // Only the fan or the screen: that was for the game, and must not
                // leave the console in Ultra (Odin, 28/12/2026).
                val chosen = now != during && (now.mode != during?.mode || now.mode == before?.mode)
                if (before == null || chosen) state(now) else apply(before)
            }
        }
    }

    private suspend fun apply(wanted: AynSettings): SupervisorState {
        var got = exchange(wanted)
        // AYN's service carries the mode out a moment later, and then sets the
        // fan it links to that mode (off, for Normal): ask for ours once more.
        var settled = 0
        for (attempt in 1..WAITS) {
            delay(WAIT_MS)
            got = exchange(null)
            val floor = gpuFloor()
            when {
                floor != null && floor != FLOORS[got.mode] -> settled = 0
                !ceilingFollows(got) -> settled = 0
                got == wanted -> if (++settled == SETTLED) break
                got.mode == wanted.mode -> {
                    settled = 0
                    got = exchange(wanted)
                }
                else -> break // the person changed it meanwhile
            }
        }
        return state(got, wanted)
    }

    private fun state(now: AynSettings, wanted: AynSettings = now): SupervisorState {
        val inGame = before() != null
        val active = choiceFor(now)
        val floor = gpuFloor()
        val problem = when {
            now != wanted -> "o Android não guardou o pedido."
            floor == null -> "o kernel não informa o modo da GPU."
            floor != FLOORS[now.mode] -> "o serviço da AYN ainda não aplicou o modo."
            !ceilingFollows(now) -> "o teto de velocidade ainda não mudou."
            else -> ""
        }
        val m = meters()
        val slowed = cooling()
        val (cpuKhz, gpuMhz) = held(active.mode)
        return SupervisorState(
            global = before()?.let(::choiceFor) ?: active,
            inGame = inGame,
            active = active,
            verified = problem.isEmpty(),
            limited = slowed.isNotEmpty(),
            cooling = slowed,
            note = problem,
            fanCurve = now.fan.toString(),
            temperatureC = m?.cpuC,
            cpuNowMhz = m?.cpuMhz,
            gpuNowMhz = m?.gpuMhz,
            cpuMhz = if (hasCeilings) cpuKhz / 1000 else CPU_MAX_MHZ,
            gpuMhz = if (hasCeilings) minOf(gpuMhz, gpuTopMhz) else gpuTopMhz,
        )
    }

    /** True as well when teto.sh is not running: then there is no ceiling to follow. */
    private fun ceilingFollows(now: AynSettings): Boolean {
        val set = ceiling() ?: return true
        return set == CEILINGS[choiceFor(now).mode]
    }

    private fun before() = AynSettings.parse(prefs.getString(BEFORE, null))

    companion object {
        private const val BEFORE = "before"
        private const val DURING = "during"
        private const val WAITS = 35
        private const val SETTLED = 5
        private const val WAIT_MS = 100L
        private const val CPU_MAX_MHZ = 3_187
        /** teto.sh, first heat step of a mode that already has Balanceado's ceiling. */
        private const val HALF_STEP_KHZ = 2_342_400
        private const val GPU_STOCK_MHZ = 680

        /** min_pwrlevel in each AYN mode, read on the Odin 2 Portal, firmware V1.0.0.338. */
        private val FLOORS = mapOf(0 to 4, 1 to 2, 2 to 1)

        /** What teto.sh calls each mode. */
        private val CEILINGS = mapOf(
            PowerProfile.ECO to "eco", PowerProfile.BALANCED to "balanceado",
            PowerProfile.PERFORMANCE to "performance", PowerProfile.ULTRA to "ultra",
        )

        fun settingsFor(choice: PowerChoice) = when (choice.mode) {
            PowerProfile.ECO -> AynSettings(0, VendorFan.QUIET.value, choice.refreshHz)
            PowerProfile.BALANCED -> AynSettings(0, VendorFan.SMART.value, choice.refreshHz)
            PowerProfile.PERFORMANCE -> AynSettings(1, VendorFan.SMART.value, choice.refreshHz)
            PowerProfile.ULTRA -> AynSettings(2, VendorFan.SMART.value, choice.refreshHz) // Sport starts at full speed on a cold chip
        }

        fun choiceFor(now: AynSettings): PowerChoice {
            val mode = when {
                now.mode == 2 -> PowerProfile.ULTRA
                now.mode == 1 -> PowerProfile.PERFORMANCE
                now.fan == VendorFan.QUIET.value && now.hz == 60 -> PowerProfile.ECO
                else -> PowerProfile.BALANCED
            }
            return PowerChoice(mode, now.hz)
        }

        /** Null when the Ponte is not installed. */
        fun of(context: Context): AynSupervisorClient? {
            val resolver = context.contentResolver
            val bridge = Uri.parse("content://org.valhallaos.ponte")
            context.packageManager.resolveContentProvider("org.valhallaos.ponte", 0) ?: return null
            val floor = File("/sys/class/kgsl/kgsl-3d0/min_pwrlevel")
            val ceiling = File("/dev/valhalla/modo")
            val heat = File("/dev/valhalla/calor")
            val clocks = File("/sys/class/kgsl/kgsl-3d0/freq_table_mhz")
            return AynSupervisorClient(
                exchange = { wanted ->
                    val out = try {
                        val args = wanted?.let {
                            Bundle().apply { putInt("mode", it.mode); putInt("fan", it.fan); putInt("hz", it.hz) }
                        }
                        resolver.call(bridge, if (wanted == null) "get" else "set", null, args)
                    } catch (e: RuntimeException) { // refused, or the Ponte died
                        throw IOException("a Ponte recusou o pedido.", e)
                    } ?: throw IOException("a Ponte não respondeu.")
                    AynSettings(out.getInt("mode", -1), out.getInt("fan", -1), out.getInt("hz", -1))
                },
                prefs = context.getSharedPreferences("ayn", Context.MODE_PRIVATE),
                gpuFloor = { runCatching { floor.readText().trim().toInt() }.getOrNull() },
                meters = DeviceMeters()::read,
                ceiling = { runCatching { ceiling.readText().trim() }.getOrNull() },
                heat = { runCatching { heat.readText().trim() }.getOrNull() },
                gpuTopMhz = runCatching { clocks.readText().trim().substringBefore(' ').toInt() }.getOrDefault(GPU_STOCK_MHZ),
            )
        }
    }
}
