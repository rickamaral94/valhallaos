package org.valhallaos.launcher

import android.content.Context
import android.content.ContextWrapper
import android.media.AudioDeviceInfo
import android.media.audiofx.AudioEffect
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.console.Speakers
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.ConsoleTools
import org.valhallaos.launcher.supervisor.OsSupervisorClient
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import org.valhallaos.launcher.supervisor.ScreenLight

/** What the launcher does by itself on Valhalla OS, with a daemon that only writes down. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class OptimizationsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val asked = mutableListOf<String>()

    private fun answer(line: String): String {
        asked += line
        return """{"ok":true,"global":"balanced","global_hz":60,"session":"j","effective":"ultra","refresh_hz":120,"verified":true,
            "limited":true,"cooling":"processador","note":"esfriando o processador (degrau 1)","cpu_mhz":2726,"gpu_mhz":680,"fan_level":8,
            "battery":70,"temp_c":91,"ultra":false}"""
    }

    @Test fun `the plan of the game goes with its mode, and heat is told`() = runBlocking {
        val power = Power(OsSupervisorClient(::answer) { _, _ -> true })
        assertNull(power.startGame("j", PowerChoice(PowerProfile.ULTRA, 120), CpuPlan.STEADY)) // cooling is no reason to warn
        assertEquals(listOf("session id=j mode=ultra hz=120 confirm=1 cpu=4"), asked)
        assertEquals("processador", power.state!!.cooling)
        assertEquals("Ultra Performance · esfriando", power.state!!.modeLabel)
        val tools = ConsoleTools(true, power = { """{"ok":true,"fps":60,"cooling":"GPU"}""" })
        assertEquals("GPU", tools.meters()!!.cooling)
    }

    @Test fun `on Valhalla OS the brightness needs no other app`() = runBlocking {
        assertNull(ScreenLight.of(context)) // somebody else's Android
        shadowOf(context.packageManager).setSystemFeature(SUPERVISOR_FEATURE, true)
        val resolver = context.contentResolver
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 250)
        fun now() = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
        val screen = ScreenLight.of(context)!!
        screen.sync(plugged = false)
        assertTrue(screen.on && screen.available)
        assertEquals(128, now())
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 90) // chosen by hand, on the battery
        screen.sync(plugged = true)
        assertEquals(250, now())
        screen.sync(plugged = false)
        assertEquals(90, now())
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 1) // Android decides alone
        screen.sync(plugged = true)
        assertEquals(90, now())
        assertTrue(!screen.available)
    }

    @Test fun `the curve is the one approved on the Odin`() {
        listOf(50.0 to -4.0, 100.0 to -4.0, 200.0 to 0.0, 3150.0 to -7.0, 18_000.0 to -3.0).forEach { (hz, db) ->
            assertEquals("$hz Hz", db, Speakers.gain(hz), 1e-9)
        }
        assertTrue((20..20_000 step 10).all { Speakers.gain(it.toDouble()) in -7.0..0.0 }) // never louder: never distorts
        assertTrue(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER !in Speakers.ELSEWHERE && AudioDeviceInfo.TYPE_BLUETOOTH_A2DP in Speakers.ELSEWHERE)
    }

    @Test fun `the sound is ready before the first PIN after a restart`() {
        // Android refuses the normal storage then. The launcher closed itself at every start.
        val locked = object : ContextWrapper(context) {
            override fun getSharedPreferences(name: String?, mode: Int) = throw IllegalStateException("still encrypted")
        }
        assertTrue(Speakers(locked) { error("sem efeito") }.on)
    }

    @Test fun `a console without the effect still has sound`() {
        var tries = 0
        val speakers = Speakers(context) { tries++; throw UnsupportedOperationException("sem efeito") }
        speakers.direct = true
        assertEquals(0, tries) // a heavy game: not even asked for
        speakers.direct = false
        speakers.toggle()
        assertEquals(1, tries)
        assertTrue(!speakers.on && !Speakers(context) { error("desligado") as AudioEffect }.on)
    }
}
