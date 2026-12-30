package org.valhallaos.launcher.game

import android.content.Context
import android.content.SharedPreferences
import kotlin.math.roundToInt

/**
 * What one game takes from the battery, seen while it is really played: screen
 * on and charger off. Kept per game, only on this console.
 */
class BatteryUse(private val prefs: SharedPreferences) {

    /** [charge]: what is left in the battery, in µAh. [full]: the same at 100%. */
    class Reading(val atMs: Long, val charge: Long, val full: Long, val counts: Boolean)

    private var last: Reading? = null
    private var game = ""

    /** Only the stretch between two good readings counts, so pauses and the charger leave no trace. */
    fun add(id: String, now: Reading) {
        val before = last.takeIf { game == id }
        last = now
        game = id
        if (before == null || !before.counts || !now.counts || now.full <= 0) return
        val ms = now.atMs - before.atMs
        val used = before.charge - now.charge
        if (ms !in 1..MAX_GAP_MS || used < 0) return
        var (time, share) = saved(id)
        // Old sessions weigh less and less: a new driver or mode shows up soon.
        if (time > KEEP_MS) {
            share *= KEEP_MS / time
            time = KEEP_MS
        }
        prefs.edit().putString(id, "${time + ms} ${share + used.toDouble() / now.full}").apply()
    }

    private fun saved(id: String): Pair<Double, Double> {
        val parts = prefs.getString(id, null)?.split(' ')?.mapNotNull { it.toDoubleOrNull() }
        return if (parts?.size == 2 && parts.all { it >= 0 && it.isFinite() }) parts[0] to parts[1] else 0.0 to 0.0
    }

    /** Percent of the battery per hour, or null before [ENOUGH_MS] of play. */
    fun perHour(id: String): Double? {
        val (time, share) = saved(id)
        return if (time < ENOUGH_MS || share <= 0) null else share * 100 / (time / HOUR_MS)
    }

    /** For the game's page. */
    fun summary(id: String): String? = perHour(id)?.let { "${it.roundToInt().coerceAtLeast(1)}% por hora  ·  ${hours(100 / it)} com carga cheia" }

    companion object {
        private const val HOUR_MS = 3_600_000.0
        private const val KEEP_MS = 3 * HOUR_MS
        const val ENOUGH_MS = 10 * 60_000L
        const val EVERY_MS = 30_000L
        private const val MAX_GAP_MS = 2 * EVERY_MS

        fun of(context: Context) = BatteryUse(context.applicationContext.getSharedPreferences("battery", Context.MODE_PRIVATE))

        /** "5 h 20", in steps of ten minutes: more would be a promise. */
        fun hours(hours: Double): String {
            val tens = (hours * 6).toInt().coerceIn(0, 99 * 6)
            val h = tens / 6
            val m = tens % 6 * 10
            return if (h == 0) "$m min" else if (m == 0) "$h h" else "$h h $m"
        }
    }
}
