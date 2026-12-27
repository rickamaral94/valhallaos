package org.valhallaos.launcher.game

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.valhallaos.launcher.model.GameTuning

/**
 * Tools chosen per game, and the TV options. One instance for the whole
 * process: the touch editor changes it from on top of the game. Main thread.
 */
class GamePrefs private constructor(private val prefs: SharedPreferences) {

    private val tunings = mutableStateMapOf<String, GameTuning>().apply {
        prefs.all.forEach { (key, value) ->
            if (key.startsWith(GAME) && value is String) put(key.removePrefix(GAME), GameTuning.parse(value))
        }
    }

    fun tuning(id: String): GameTuning = tunings[id] ?: GameTuning()

    fun setTuning(id: String, tuning: GameTuning) {
        if (tuning.isDefault) {
            tunings.remove(id)
            prefs.edit().remove(GAME + id).apply()
        } else {
            tunings[id] = tuning
            prefs.edit().putString(GAME + id, tuning.save()).apply()
        }
    }

    /** Open games on the TV itself instead of mirroring the built-in screen. */
    var directToTv by mutableStateOf(prefs.getBoolean(DIRECT, false))
        private set

    /** Built-in screen off while a game is on the TV. */
    var panelOffOnTv by mutableStateOf(prefs.getBoolean(PANEL_OFF, false))
        private set

    /** The bar at the edge of the game that opens the side menu. */
    var sideMenu by mutableStateOf(prefs.getBoolean(SIDE_MENU, true))
        private set

    fun toggleSideMenu() {
        sideMenu = !sideMenu
        prefs.edit().putBoolean(SIDE_MENU, sideMenu).apply()
    }

    fun toggleDirectToTv() {
        directToTv = !directToTv
        prefs.edit().putBoolean(DIRECT, directToTv).apply()
    }

    fun togglePanelOffOnTv() {
        panelOffOnTv = !panelOffOnTv
        prefs.edit().putBoolean(PANEL_OFF, panelOffOnTv).apply()
    }

    companion object {
        private const val GAME = "game:"
        private const val DIRECT = "tv:direct"
        private const val SIDE_MENU = "sideMenu"
        private const val PANEL_OFF = "tv:panelOff"
        private var instance: GamePrefs? = null

        fun of(context: Context): GamePrefs = instance
            ?: GamePrefs(context.applicationContext.getSharedPreferences("tools", Context.MODE_PRIVATE)).also { instance = it }
    }
}
