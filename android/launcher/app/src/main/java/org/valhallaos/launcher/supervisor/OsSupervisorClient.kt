package org.valhallaos.launcher.supervisor

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import java.io.IOException

/**
 * Talks to `valhallad`: one line out, one line of JSON back.
 *
 * @param exchange sends a line and returns the answer.
 * @param refreshRate the screen rate is an Android setting, not a kernel one,
 *   so the launcher applies it. Returns false when Android refused.
 */
class OsSupervisorClient(
    private val exchange: (String) -> String = valhallad,
    private val refreshRate: (hz: Int, locked: Boolean) -> Boolean,
) : SupervisorClient {

    override val isSimulated = false

    override suspend fun request(request: SupervisorRequest) = exchangeRequest(request, applyScreen = true)

    // The drawer must never write display settings or apply a profile.
    override suspend fun observe() = exchangeRequest(SupervisorRequest.Status, applyScreen = false)

    private suspend fun exchangeRequest(request: SupervisorRequest, applyScreen: Boolean): SupervisorResult =
        withContext(Dispatchers.IO) {
            try {
                val answer = JSONObject(exchange(line(request)))
                if (!answer.getBoolean("ok")) {
                    SupervisorResult.Denied(answer.getString("error"))
                } else {
                    val state = parse(answer)
                    SupervisorResult.Accepted(if (applyScreen) withScreen(state) else state)
                }
            } catch (e: IOException) {
                SupervisorResult.Denied("O serviço de energia não respondeu.")
            } catch (e: JSONException) {
                SupervisorResult.Denied("O serviço de energia respondeu algo inesperado.")
            }
        }

    private fun withScreen(state: SupervisorState): SupervisorState {
        // Fixed during a game; outside it Android may slow down to save power.
        if (refreshRate(state.active.refreshHz, state.inGame)) return state
        return state.copy(verified = false, note = "O Android não aceitou ${state.active.refreshHz} Hz na tela.")
    }

    private fun line(request: SupervisorRequest): String = when (request) {
        SupervisorRequest.Status -> "status"
        SupervisorRequest.EndGame -> "end"
        is SupervisorRequest.SetFanCurve -> "fan curve=${request.curve.ifEmpty { "auto" }}"
        is SupervisorRequest.SetGlobal -> "global ${args(request.choice)}"
        is SupervisorRequest.StartGame ->
            "session id=${shortId(request.id)} ${args(request.choice)} confirm=${if (request.ultraConfirmed) 1 else 0} cpu=${request.cpu.code}"
    }

    private fun args(choice: PowerChoice) = "mode=${choice.mode.id} hz=${choice.refreshHz}"

    /** Only identifies the game in the audit log; ROM addresses can be huge. */
    private fun shortId(id: String): String {
        val safe = Uri.encode(id.substringAfterLast('/')).filter { it.isAsciiId() }
        return safe.takeLast(MAX_ID).ifEmpty { "jogo" }
    }

    private fun Char.isAsciiId() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this in "._-%"

    private fun parse(o: JSONObject): SupervisorState {
        fun mode(key: String) = PowerProfile.byId(o.getString(key)) ?: throw JSONException("modo: ${o.getString(key)}")
        return SupervisorState(
            global = PowerChoice(mode("global"), o.getInt("global_hz")),
            inGame = o.getString("session").isNotEmpty(),
            active = PowerChoice(mode("effective"), o.getInt("refresh_hz")),
            verified = o.getBoolean("verified"),
            limited = o.getBoolean("limited"),
            cooling = o.optString("cooling"),
            note = o.getString("note"),
            cpuMhz = o.getInt("cpu_mhz"),
            gpuMhz = o.getInt("gpu_mhz"),
            fanLevel = o.getInt("fan_level"),
            fanCurve = o.optString("fan_curve"),
            batteryPercent = o.getInt("battery"),
            temperatureC = o.getInt("temp_c").takeIf { o.optBoolean("sensor_ok", true) && it in 1..120 },
            cpuNowMhz = o.optInt("cpu_now_mhz").takeIf { it in 1..5000 },
            gpuNowMhz = o.optInt("gpu_now_mhz").takeIf { it in 1..2000 },
            ultraAvailable = o.getBoolean("ultra"),
        )
    }

    private companion object {
        const val MAX_ID = 120
    }
}

private const val TIMEOUT_MS = 1_500 // a game waits this long at most

/** Replaced in tests, where there is no init and no /dev/socket. */
internal var valhallad: (String) -> String = { askDaemon("valhallad", it) }

/** Turbo and touches: a service of its own, see supervisor/src/valhalla_input.cpp. */
internal var valhallaInput: (String) -> String = { askDaemon("valhalla-input", it) }

/** [name]: the socket init created in /dev/socket. */
private fun askDaemon(name: String, line: String): String = LocalSocket().use { socket ->
    socket.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.RESERVED))
    socket.soTimeout = TIMEOUT_MS
    socket.outputStream.write("$line\n".toByteArray())
    socket.outputStream.flush()
    socket.inputStream.bufferedReader().readLine() ?: throw IOException("sem resposta")
}
