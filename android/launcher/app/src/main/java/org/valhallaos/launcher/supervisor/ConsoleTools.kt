package org.valhallaos.launcher.supervisor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** Live numbers for the in-game panel. Null: this system does not say. */
data class Meters(
    val fps: Double? = null,
    val cpuMhz: Int? = null,
    val gpuMhz: Int? = null,
    val gpuBusy: Int? = null,
    val cpuC: Int? = null,
    val gpuC: Int? = null,
    val fanLevel: Int? = null,
    /** See [SupervisorState.cooling]. */
    val cooling: String = "",
)

/**
 * The parts of Valhalla OS used while a game is running. Outside of the ROM
 * [available] is false and every request answers why, without pretending.
 */
class ConsoleTools(
    val available: Boolean,
    private val power: (String) -> String = { valhallad(it) },
    private val input: (String) -> String = { valhallaInput(it) },
    /** Read-only numbers where there is no service to ask. */
    private val direct: () -> Meters? = { null },
) {
    suspend fun meters(): Meters? = if (available) service() else withContext(Dispatchers.IO) { direct() }

    private suspend fun service(): Meters? = ask(power, "meters").getOrNull()?.let { o ->
        fun number(key: String) = o.optInt(key, -1).takeIf { it >= 0 }
        Meters(
            fps = o.optDouble("fps", -1.0).takeIf { it >= 0 },
            cpuMhz = number("cpu_mhz"), gpuMhz = number("gpu_mhz"), gpuBusy = number("gpu_busy"),
            cpuC = number("cpu_c"), gpuC = number("gpu_c"), fanLevel = number("fan_level"),
            cooling = o.optString("cooling"),
        )
    }

    /** The built-in screen, while a TV shows the image. Null when done. */
    suspend fun panel(on: Boolean): String? = problem(ask(power, "screen panel=${if (on) "on" else "off"}"))

    /** Turbo and touches, see GameTuning.plan. Null when active. */
    suspend fun startInput(plan: String): String? = problem(ask(input, "play $plan"))

    suspend fun stopInput(): String? = problem(ask(input, "stop"))

    private fun problem(result: Result<JSONObject>) = result.exceptionOrNull()?.message

    private suspend fun ask(service: (String) -> String, line: String): Result<JSONObject> {
        if (!available) return Result.failure(IOException("só funciona na ROM Valhalla"))
        // In the order asked: the end of one game must not undo the next one.
        return order.withLock {
            withContext(Dispatchers.IO) { answer(service, line) }
        }
    }

    private fun answer(service: (String) -> String, line: String): Result<JSONObject> =
        try {
            val answer = JSONObject(service(line))
            if (answer.getBoolean("ok")) Result.success(answer) else Result.failure(IOException(answer.getString("error")))
        } catch (e: IOException) {
            Result.failure(IOException("o serviço não respondeu"))
        } catch (e: JSONException) {
            Result.failure(IOException("o serviço respondeu algo inesperado"))
        }

    private companion object {
        val order = Mutex()
    }
}

fun consoleToolsFor(context: Context) =
    ConsoleTools(available = context.packageManager.hasSystemFeature(SUPERVISOR_FEATURE), direct = DeviceMeters()::read)
