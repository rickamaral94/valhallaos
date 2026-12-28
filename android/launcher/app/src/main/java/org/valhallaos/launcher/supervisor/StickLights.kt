package org.valhallaos.launcher.supervisor

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whose colour the sticks and the launcher's details share. */
enum class LightMode(val label: String, val detail: String) {
    GAME("Cor do jogo", "Segue a capa selecionada e fica na cor do jogo enquanto você joga."),
    POWER("Cor do modo de energia", "Verde, azul, laranja ou rosa, conforme o modo ativo."),
    DEVICE("Cor escolhida no Odin", "O launcher é que segue a cor do menu da AYN."),
}

/** AYN's two settings as it writes them, left and right: "1,1" and "#2BE0D8,#2BE0D8". */
data class StickState(val on: String, val colors: String) {
    val lit get() = '1' in on

    /** The left stick's colour, null when AYN wrote something else there. */
    val rgb: Int? get() = runCatching { android.graphics.Color.parseColor(colors.substringBefore(',')) }.getOrNull()
}

/**
 * The lights around the sticks, on AYN's original firmware. AYN's own app is
 * always running and carries out these settings, so there is no root here.
 *
 * The person's colour is kept and comes back with [LightMode.DEVICE]. A colour
 * that is not the last one written here was chosen in AYN's menu: it wins.
 * Call from the main thread.
 *
 * @param exchange writes when given something, and always reads back; null when it cannot.
 */
class StickLights(private val exchange: (StickState?) -> StickState?, private val prefs: SharedPreferences) {

    private val lock = Mutex()

    /** Null: this device, or the installed Ponte, has no lights to offer. */
    var state by mutableStateOf<StickState?>(null)
        private set
    var mode by mutableStateOf(LightMode.entries.firstOrNull { it.name == prefs.getString(MODE, null) } ?: LightMode.GAME)
        private set

    suspend fun refresh() {
        lock.withLock { look() }
    }

    /** Off stays off: a colour never turns the lights on. */
    suspend fun paint(rgb: Int) {
        lock.withLock {
            val now = look() ?: return
            if (mode == LightMode.DEVICE || !now.lit) return
            val color = "#%06X".format(rgb and 0xFFFFFF)
            val wanted = now.copy(colors = "$color,$color")
            if (wanted == now) return
            val last = prefs.getString(LAST, null)
            // Written down first: ended halfway, the launcher must still know this colour as its own.
            prefs.edit().putString(ORIGINAL, prefs.getString(ORIGINAL, null) ?: now.colors).putString(LAST, wanted.colors).commit()
            if (send(wanted)?.colors != wanted.colors) prefs.edit().putString(LAST, last).commit()
        }
    }

    /** Choosing a colour also turns the lights on. */
    suspend fun choose(next: LightMode) {
        lock.withLock {
            val now = look() ?: return
            val original = prefs.getString(ORIGINAL, null)
            val back = if (next == LightMode.DEVICE && original != null) original else now.colors
            keep(next)
            val wanted = StickState(if (now.lit) now.on else ON, back)
            if (wanted != now) send(wanted)
        }
    }

    suspend fun toggle() {
        lock.withLock {
            val now = look() ?: return
            send(now.copy(on = if (now.lit) OFF else ON))
        }
    }

    private suspend fun look(): StickState? {
        val now = send(null) ?: return null
        val last = prefs.getString(LAST, null)
        if (last != null && last != now.colors) keep(LightMode.DEVICE)
        return now
    }

    private fun keep(next: LightMode) {
        mode = next
        val edit = prefs.edit().putString(MODE, next.name)
        if (next == LightMode.DEVICE) edit.remove(ORIGINAL).remove(LAST)
        edit.commit()
    }

    private suspend fun send(wanted: StickState?): StickState? =
        withContext(Dispatchers.IO) { exchange(wanted) }.also { state = it }

    companion object {
        private const val MODE = "mode"
        private const val ORIGINAL = "original"
        private const val LAST = "last"
        private const val ON = "1,1"
        private const val OFF = "0,0"

        /** What to watch, for changes made in AYN's menu. */
        val SETTINGS = listOf("joystick_light_enabled", "joystick_led_light_picker_color")

        /** Null when the Ponte is not installed; one older than 1.2 answers nothing. */
        fun of(context: Context): StickLights? {
            context.packageManager.resolveContentProvider("org.valhallaos.ponte", 0) ?: return null
            val resolver = context.contentResolver
            return StickLights(
                exchange = { wanted ->
                    val args = wanted?.let { Bundle().apply { putString("on", it.on); putString("colors", it.colors) } }
                    try {
                        resolver.call(Uri.parse("content://org.valhallaos.ponte"), "light", null, args)?.let {
                            StickState(it.getString("on", OFF), it.getString("colors", ""))
                        }
                    } catch (e: RuntimeException) {
                        null
                    }
                },
                prefs = context.getSharedPreferences("lights", Context.MODE_PRIVATE),
            )
        }
    }
}
