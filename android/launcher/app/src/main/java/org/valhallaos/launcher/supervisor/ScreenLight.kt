package org.valhallaos.launcher.supervisor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One brightness for the battery and another for the charger, on Valhalla
 * OS and on AYN's original firmware. On the Portal, 98% to 50% saved 0.5 W in a game's scene and 2.2 W on
 * a white page (28/12/2026).
 *
 * It only acts when the cable comes or goes. What the person sets in between, on
 * Android's own bar, is kept as the brightness of that side. Call from the main thread.
 *
 * @param exchange writes when given something, and always reads back; null when it
 * cannot, or when Android's automatic brightness is on.
 */
class ScreenLight(private val exchange: (Int?) -> Int?, private val prefs: SharedPreferences, onAtFirst: Boolean = false) {

    private val lock = Mutex()

    /** False: the installed Ponte does not change the brightness. */
    var available by mutableStateOf(false)
        private set
    var on by mutableStateOf(prefs.getBoolean(ON, onAtFirst))
        private set

    /** Percent on the battery and on the charger, for the settings page. */
    var levels by mutableStateOf(0 to 0)
        private set

    /** Also catches a cable that came or went while the launcher was not running. */
    suspend fun sync(plugged: Boolean) = lock.withLock { follow(plugged) }

    /** The brightness of the moment becomes the charger's, the first time. */
    suspend fun toggle(plugged: Boolean) = lock.withLock {
        val now = send(null) ?: return@withLock
        on = !on
        val edit = prefs.edit().putBoolean(ON, on)
        if (on) {
            if (!prefs.contains(key(true))) edit.putInt(key(true), now)
            edit.putBoolean(SIDE, plugged)
        }
        edit.commit()
        if (on && !plugged) send(prefs.getInt(key(false), BATTERY))
        follow(plugged)
    }

    private suspend fun follow(plugged: Boolean) {
        val now = send(null) ?: return
        val before = prefs.getBoolean(SIDE, true)
        if (on && before != plugged) {
            val wanted = prefs.getInt(key(plugged), if (plugged) now else BATTERY)
            val old = prefs.getInt(key(before), now)
            // Written down first: ended halfway, this side must not be taken for the other.
            prefs.edit().putInt(key(before), now).putBoolean(SIDE, plugged).commit()
            if (wanted != now && send(wanted) != wanted) {
                prefs.edit().putInt(key(before), old).putBoolean(SIDE, before).commit()
            }
        }
        val current = send(null) ?: return
        val side = prefs.getBoolean(SIDE, true)
        fun percent(of: Boolean) = Math.round((if (on && of == side) current else prefs.getInt(key(of), if (of) current else BATTERY)) / 2.55f)
        levels = percent(false) to percent(true)
    }

    private suspend fun send(wanted: Int?): Int? =
        withContext(Dispatchers.IO) { exchange(wanted) }.also { available = it != null }

    /** For as long as the launcher's process lives, games included. */
    fun watch(context: Context, scope: CoroutineScope = MainScope()) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // Not [plugged]: the battery's own notice may arrive after this one.
                scope.launch { sync(intent.action == Intent.ACTION_POWER_CONNECTED) }
            }
        }
        val filter = IntentFilter(Intent.ACTION_POWER_CONNECTED).apply { addAction(Intent.ACTION_POWER_DISCONNECTED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    companion object {
        /** Half of Android's bar, which is linear on the Portal. */
        const val BATTERY = 128
        private const val ON = "on"
        private const val SIDE = "plugged"
        private fun key(plugged: Boolean) = if (plugged) "charger" else "battery"

        fun plugged(context: Context): Boolean =
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

        private fun ofSystem(context: Context): ScreenLight {
            val resolver = context.contentResolver
            fun read(key: String) = Settings.System.getInt(resolver, key, -1)
            return ScreenLight(
                exchange = { wanted ->
                    try {
                        if (read(Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                            null
                        } else {
                            if (wanted != null) Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, wanted)
                            read(Settings.System.SCREEN_BRIGHTNESS).takeIf { it > 0 }
                        }
                    } catch (e: RuntimeException) { // no permission to write settings
                        null
                    }
                },
                prefs = context.getSharedPreferences("screen", Context.MODE_PRIVATE),
                onAtFirst = true, // what the person already uses on AYN's firmware
            )
        }

        /** Null when there is neither Valhalla OS nor the Ponte; a Ponte older than 1.6 answers nothing. */
        fun of(context: Context): ScreenLight? {
            if (context.packageManager.hasSystemFeature(SUPERVISOR_FEATURE)) return ofSystem(context)
            context.packageManager.resolveContentProvider("org.valhallaos.ponte", 0) ?: return null
            val resolver = context.contentResolver
            return ScreenLight(
                exchange = { wanted ->
                    val args = wanted?.let { Bundle().apply { putInt("brightness", it) } }
                    try {
                        resolver.call(Uri.parse("content://org.valhallaos.ponte"), "screen", null, args)
                            ?.getInt("brightness", -1)?.takeIf { it > 0 }
                    } catch (e: RuntimeException) {
                        null
                    }
                },
                prefs = context.getSharedPreferences("screen", Context.MODE_PRIVATE),
            )
        }
    }
}
