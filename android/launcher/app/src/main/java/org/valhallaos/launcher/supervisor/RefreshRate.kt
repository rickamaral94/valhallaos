package org.valhallaos.launcher.supervisor

import android.content.ContentResolver
import android.provider.Settings

/**
 * Screen refresh rate, through the same settings Android's own "smooth
 * display" uses (DisplayModeDirector). Only a privileged system app may write
 * them, which is how the ROM installs the launcher.
 */
class RefreshRate(private val resolver: ContentResolver) {

    /** [locked]: never below [hz]; otherwise [hz] is just the maximum. */
    fun apply(hz: Int, locked: Boolean): Boolean = try {
        val rate = hz.toFloat()
        val floor = if (locked) rate else 0f
        // The minimum must not pass the maximum on the way.
        if (read(MIN) > rate) put(MIN, floor)
        put(PEAK, rate)
        put(MIN, floor)
        read(PEAK) == rate && read(MIN) == floor
    } catch (e: SecurityException) {
        false
    } catch (e: IllegalArgumentException) { // "You cannot keep your settings in the secure settings"
        false
    }

    private fun put(key: String, value: Float) {
        if (read(key) != value) Settings.System.putFloat(resolver, key, value)
    }

    private fun read(key: String) = Settings.System.getFloat(resolver, key, -1f)

    private companion object {
        const val PEAK = "peak_refresh_rate"
        const val MIN = "min_refresh_rate"
    }
}
