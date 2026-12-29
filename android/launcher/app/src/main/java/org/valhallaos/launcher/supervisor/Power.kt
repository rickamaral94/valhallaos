package org.valhallaos.launcher.supervisor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.valhallaos.launcher.data.timed
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

/** The console's energy state for the UI. Call from the main thread. */
class Power(private val client: SupervisorClient) {

    private val lock = Mutex()
    val isSimulated = client.isSimulated
    val isVendor = client.isVendor
    val hasCeilings get() = client.hasCeilings
    /** On Valhalla OS, only what the kernel really has: without the 692 table, Ultra is Performance. */
    val gpuTopMhz get() = if (!isVendor && state?.ultraAvailable == false) PowerProfile.PERFORMANCE.gpuMaxMhz else client.gpuTopMhz
    fun cooling() = client.cooling()

    /** Counts the games asked for, so that a late "the game ended" never hits the next one. */
    var launches = 0

    /** Last state confirmed by the daemon. Null: it has not answered. */
    var state by mutableStateOf<SupervisorState?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    suspend fun sample(): SupervisorState? = lock.withLock {
        if (isSimulated) return@withLock null
        (client.observe() as? SupervisorResult.Accepted)?.state
    }

    suspend fun refresh() {
        send(SupervisorRequest.Status)
    }

    /** Returns what to tell the person, true to what really happened. */
    suspend fun setGlobal(choice: PowerChoice): String {
        val now = send(SupervisorRequest.SetGlobal(choice)) ?: return "Não aplicado: $problem"
        return when {
            isSimulated -> "Prévia: nada mudou no aparelho."
            now.inGame -> "${choice.label} vale quando o jogo terminar."
            now.active != choice -> "Agora em ${now.active.label}: ${now.note}"
            !now.verified -> "Não confirmado pelo sistema: ${now.note}"
            else -> "${choice.label} ativado."
        }
    }

    /**
     * Before a game opens. Returns a warning only when it will not run as the
     * person chose. A silent daemon never keeps a game from opening.
     */
    suspend fun startGame(id: String, choice: PowerChoice, cpu: CpuPlan = CpuPlan.NORMAL): String? {
        if (isSimulated) return null
        val now = send(SupervisorRequest.StartGame(id, choice, ultraConfirmed = true, cpu))
            ?: return "Modo do jogo não aplicado: $problem"
        return when {
            now.active.mode != choice.mode -> "Abrindo em ${now.active.mode.label}: ${now.note}"
            !now.verified -> "Modo do jogo não confirmado: ${now.note}"
            else -> null
        }
    }

    /**
     * Opens a game while its mode is still being set: AYN's service takes 1.6 s
     * for that (Odin, 28/12/2026). Another refresh rate is waited for, so that the
     * game does not start in the middle of the change. [room]: also waited for.
     * Returns a warning, as [startGame] does, with the game already open.
     */
    suspend fun openWith(id: String, choice: PowerChoice, room: Job?, cpu: CpuPlan = CpuPlan.NORMAL, open: () -> Boolean): String? = coroutineScope {
        launches++
        val sameScreen = state?.active?.refreshHz == choice.refreshHz
        // Undispatched: it holds the lock before the game opens, so a quick
        // return to the launcher still ends the game after this.
        val mode = async(start = CoroutineStart.UNDISPATCHED) { timed("modo de energia") { startGame(id, choice, cpu) } }
        if (!sameScreen) mode.await()
        room?.join()
        if (open()) return@coroutineScope mode.await()
        mode.await()
        endGame()
        null
    }

    /** Empty [curve]: back to the energy mode's own. Returns what to tell, null when all is well. */
    suspend fun setFanCurve(curve: String): String? {
        val now = send(SupervisorRequest.SetFanCurve(curve)) ?: return "Ventoinha não ajustada: $problem"
        return if (isSimulated || now.verified) null else "Não confirmado pelo sistema: ${now.note}"
    }

    /** Back in the launcher: the console's own mode returns. */
    suspend fun endGame() {
        send(SupervisorRequest.EndGame)
    }

    /** One at a time: "end" must never overtake the next game's start. */
    private suspend fun send(request: SupervisorRequest): SupervisorState? =
        when (val result = lock.withLock { client.request(request) }) {
            is SupervisorResult.Accepted -> result.state.also {
                state = it
                problem = null
            }
            is SupervisorResult.Denied -> {
                problem = result.reason
                // A refused choice says nothing about what is running.
                if (request == SupervisorRequest.Status) state = null
                null
            }
        }
}
