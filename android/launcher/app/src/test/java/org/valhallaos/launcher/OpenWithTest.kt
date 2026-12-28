package org.valhallaos.launcher

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.SupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.valhallaos.launcher.supervisor.SupervisorState

/** What happens first when a game opens; [set] is the moment AYN's service finishes the mode. */
@RunWith(RobolectricTestRunner::class)
class OpenWithTest {
    private val steps = mutableListOf<String>()
    private val set = CompletableDeferred<Unit>()
    private var confirmed = true
    private val console = PowerChoice(PowerProfile.BALANCED, 120)
    private val ultra = PowerChoice(PowerProfile.ULTRA, 120)
    private val power = Power(object : SupervisorClient {
        override val isSimulated = false
        override suspend fun observe() = request(SupervisorRequest.Status)
        override suspend fun request(request: SupervisorRequest): SupervisorResult = when (request) {
            is SupervisorRequest.StartGame -> {
                steps += "asked"
                set.await()
                steps += "set"
                SupervisorResult.Accepted(SupervisorState(console, true, request.choice, confirmed, note = "nota"))
            }
            SupervisorRequest.EndGame -> SupervisorResult.Accepted(SupervisorState(console)).also { steps += "end" }
            else -> SupervisorResult.Accepted(SupervisorState(console))
        }
    })

    private fun open(choice: PowerChoice = ultra, room: Job? = null, works: Boolean = true, meanwhile: suspend () -> Unit = {}): String? =
        runBlocking {
            power.refresh()
            var warning: String? = null
            val opening = launch { warning = power.openWith("j", choice, room) { steps += "open"; works } }
            repeat(5) { yield() }
            meanwhile()
            set.complete(Unit)
            opening.join()
            warning
        }

    @Test fun `the game opens while the mode is being set`() {
        assertNull(open())
        assertEquals(listOf("asked", "open", "set"), steps)
    }

    @Test fun `another refresh rate is waited for`() {
        open(PowerChoice(PowerProfile.ECO, 60))
        assertEquals(listOf("asked", "set", "open"), steps)
    }

    @Test fun `memory is waited for`() {
        val room = Job()
        open(room = room) { assertEquals(listOf("asked"), steps); room.complete(); repeat(5) { yield() } }
        assertEquals(listOf("asked", "open", "set"), steps)
    }

    @Test fun `a mode that did not take effect is told with the game open`() {
        confirmed = false
        assertEquals("Modo do jogo não confirmado: nota", open())
    }

    @Test fun `a game that does not open gives the console its mode back`() {
        assertNull(open(works = false))
        assertEquals(listOf("asked", "open", "set", "end"), steps)
    }

    @Test fun `a quick return to the launcher ends the game after its mode was set`() {
        runBlocking {
            power.refresh()
            val opening = launch { power.openWith("j", ultra, null) { steps += "open"; true } }
            repeat(5) { yield() }
            val back = launch { power.endGame() }
            repeat(5) { yield() }
            set.complete(Unit)
            opening.join()
            back.join()
        }
        assertEquals(listOf("asked", "open", "set", "end"), steps)
    }
}
