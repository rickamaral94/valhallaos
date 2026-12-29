package org.valhallaos.launcher.console

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.valhallaos.launcher.ui.Choice
import org.valhallaos.launcher.ui.Question
import org.valhallaos.launcher.ui.QuestionBox
import org.valhallaos.launcher.ui.isConsole
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme

/**
 * What holding the power button opens, over a game too, in place of Android's
 * menu. Android lets that button call the assistant, and on Valhalla OS the
 * assistant is this screen. If Android refuses, its own menu stays.
 */
class PowerMenu : ComponentActivity() {
    private var cursor by mutableIntStateOf(0)
    private var note by mutableStateOf("O que não foi salvo no jogo se perde.")
    private val question
        get() = Question(
            "Desligar o console", note,
            listOf(Choice("Cancelar") { finish() }, Choice("Desligar") { end("shutdown") }, Choice("Reiniciar") { end("reboot") }),
        )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isConsole(this)) return finish()
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        setContent { ValhallaLauncherTheme { QuestionBox(question, cursor, { question.choices[it].pick() }, ::finish) } }
    }

    /** Left behind by Home or by the screen turning off, it must not be waiting later. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val act: () -> Unit = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> ({ cursor = (cursor - 1).coerceAtLeast(0) })
            KeyEvent.KEYCODE_DPAD_DOWN -> ({ cursor = (cursor + 1).coerceAtMost(question.choices.lastIndex) })
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> ({ question.choices[cursor].pick() })
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> ({ finish() })
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) act()
        return true
    }

    /** PowerManager.reboot is public and shutdown is not (rom/package/sysconfig.xml). */
    @SuppressLint("PrivateApi", "SoonBlockedPrivateApi")
    private fun end(how: String) {
        val power = getSystemService(PowerManager::class.java)
        try {
            if (how == "reboot") return power.reboot(null)
            val bool = Boolean::class.javaPrimitiveType
            PowerManager::class.java.getMethod("shutdown", bool, String::class.java, bool).invoke(power, false, "userrequested", false)
        } catch (e: ReflectiveOperationException) {
            refused(e)
        } catch (e: SecurityException) {
            refused(e)
        }
    }

    private fun refused(e: Exception) {
        Log.w("Valhalla", "power", e)
        note = "O sistema não deixou. Segure o botão de ligar por uns 10 segundos."
    }

    companion object {
        /** Asked again at every start: another assistant may have taken the place. */
        fun takeButton(context: Context) {
            val me = ComponentName(context, PowerMenu::class.java).flattenToShortString()
            try {
                val resolver = context.contentResolver
                if (Settings.Secure.getString(resolver, "assistant") != me) Settings.Secure.putString(resolver, "assistant", me)
                if (Settings.Global.getInt(resolver, LONG_PRESS, -1) != ASSISTANT) Settings.Global.putInt(resolver, LONG_PRESS, ASSISTANT)
            } catch (e: SecurityException) {
                Log.w("Valhalla", "Android's power menu stays", e)
            }
        }

        // Settings.Global.POWER_BUTTON_LONG_PRESS and PhoneWindowManager's value for the assistant
        private const val LONG_PRESS = "power_button_long_press"
        private const val ASSISTANT = 5
    }
}
