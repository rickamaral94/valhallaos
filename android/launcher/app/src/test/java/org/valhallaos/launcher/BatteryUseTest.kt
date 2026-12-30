package org.valhallaos.launcher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.valhallaos.launcher.game.BatteryUse

@RunWith(RobolectricTestRunner::class)
class BatteryUseTest {
    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("battery", Context.MODE_PRIVATE)
    private var use = BatteryUse(prefs)
    private var at = 0L
    private var charge = 8_000_000L

    /** [minutes] of play at [perHour] percent of an 8000 mAh battery. */
    private fun play(id: String, minutes: Int, perHour: Double, counts: Boolean = true) = repeat(minutes * 2) {
        at += 30_000
        charge -= (8_000_000 * perHour / 100 / 120).toLong()
        use.add(id, BatteryUse.Reading(at, charge, 8_000_000, counts))
    }

    @Test
    fun `it says nothing before ten minutes and the right rate after`() {
        play("a", 9, 20.0)
        assertNull(use.summary("a"))
        play("a", 5, 20.0)
        assertEquals(20.0, use.perHour("a")!!, 0.1)
        assertEquals("20% por hora  ·  5 h com carga cheia", BatteryUse(prefs).summary("a")!!.replace("4 h 50", "5 h"))
        assertNull(use.summary("b"))
    }

    @Test
    fun `the charger, the screen off and long pauses do not count`() {
        play("a", 20, 20.0)
        play("a", 60, 2.0, counts = false)
        at += 3_600_000 // asleep
        charge -= 100_000
        play("a", 1, 20.0)
        play("b", 30, 40.0)
        assertEquals(20.0, use.perHour("a")!!, 0.1)
        assertEquals(40.0, use.perHour("b")!!, 0.1)
        charge += 2_000_000 // charged in between
        play("a", 5, 20.0)
        assertEquals(20.0, use.perHour("a")!!, 0.1)
    }

    @Test
    fun `a change shows up and damage is ignored`() {
        play("a", 600, 20.0)
        play("a", 300, 10.0)
        assertEquals(true, use.perHour("a")!! < 13)
        prefs.edit().putString("x", "NaN lixo").putString("y", "-5 3").apply()
        assertNull(use.perHour("x"))
        assertNull(use.perHour("y"))
    }

    @Test
    fun `time is told in steps of ten minutes`() {
        assertEquals(listOf("0 min", "50 min", "1 h", "5 h 20"), listOf(0.1, 0.9, 1.05, 5.4).map(BatteryUse::hours))
    }
}
