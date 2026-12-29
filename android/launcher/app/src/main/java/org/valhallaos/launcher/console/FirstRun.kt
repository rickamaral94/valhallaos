package org.valhallaos.launcher.console

import android.app.AlarmManager
import android.content.ContentResolver
import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import java.util.TimeZone

/**
 * The first start of a new console. Valhalla OS comes without LineageOS's and
 * Google's setup assistants (rom/package/package.py), and until somebody tells
 * Android that the setup is over it keeps the Home button and more switched off.
 * That is said at once; the welcome page stays until the person leaves it.
 */
class FirstRun(private val context: Context) {
    private val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)

    /** Whether the welcome page is still to be shown. */
    var pending by mutableStateOf(prefs.getBoolean("pending", false))
        private set

    fun begin() {
        val resolver = context.contentResolver
        if (Settings.Global.getInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1) != 0) return
        try {
            // Without it Android hands no list of Wi-Fi networks to any app.
            if (Settings.Secure.getInt(resolver, Settings.Secure.LOCATION_MODE, 0) == 0) {
                Settings.Secure.putInt(resolver, Settings.Secure.LOCATION_MODE, Settings.Secure.LOCATION_MODE_HIGH_ACCURACY)
            }
            Settings.Secure.putInt(resolver, "user_setup_complete", 1)
            prefs.edit(commit = true) { putBoolean("pending", true) } // before the mark that is not looked at again
            Settings.Global.putInt(resolver, Settings.Global.DEVICE_PROVISIONED, 1)
            pending = true
        } catch (e: SecurityException) {
            Log.w("Valhalla", "the setup stays open", e)
        }
    }

    fun finish() {
        prefs.edit { putBoolean("pending", false) }
        pending = false
    }
}

/** Time zones by the name people use. The first one is what the console comes with. */
enum class Zone(val id: String, val label: String) {
    BRASILIA("America/Sao_Paulo", "Brasília"), MANAUS("America/Manaus", "Manaus, Cuiabá, Campo Grande"), ACRE("America/Rio_Branco", "Rio Branco"),
    NORONHA("America/Noronha", "Fernando de Noronha"), LISBON("Europe/Lisbon", "Lisboa"),
    ;

    companion object {
        /** The zone in use, in words; somewhere else shows Android's own name for it. */
        fun now(): String = TimeZone.getDefault().let { zone -> entries.firstOrNull { it.id == zone.id }?.label ?: zone.id.substringAfterLast('/').replace('_', ' ') }
    }

    /** False if Android refused. */
    fun choose(context: Context): Boolean = try {
        Settings.Global.putInt(context.contentResolver, Settings.Global.AUTO_TIME_ZONE, 0)
        context.getSystemService(AlarmManager::class.java).setTimeZone(id)
        TimeZone.setDefault(TimeZone.getTimeZone(id))
        true
    } catch (e: SecurityException) {
        false
    }
}

private const val PALETTE = "theme_customization_overlay_packages"

/**
 * What is still Android's (permission boxes, warnings, advanced settings) wears
 * the launcher's colour: Android derives its whole palette from this one.
 */
fun wearOurColors(resolver: ContentResolver) {
    val ours = listOf(
        "system_palette" to "FF0E7C86", "accent_color" to "FF0E7C86", "color_source" to "preset", "theme_style" to "VIBRANT",
    ).joinToString(",", "{", "}") { (key, value) -> "\"android.theme.customization.$key\":\"$value\"" }
    try {
        // Android adds a date of its own to it: compare what matters.
        if ("\"FF0E7C86\"" !in Settings.Secure.getString(resolver, PALETTE).orEmpty()) Settings.Secure.putString(resolver, PALETTE, ours)
    } catch (e: SecurityException) {
        Log.w("Valhalla", "Android keeps its colours", e)
    }
}
