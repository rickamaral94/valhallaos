package org.valhallaos.launcher

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.game.GameSessionService
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.supervisorFor
import org.valhallaos.launcher.ui.GamepadRouter
import org.valhallaos.launcher.ui.ValhallaLauncherApp
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme

/**
 * Home activity (HOME/LAUNCHER in the manifest). On Valhalla OS the energy
 * modes are carried out by the system; anywhere else they are a preview.
 */
class MainActivity : ComponentActivity() {

    private val power by lazy { Power(supervisorFor(applicationContext)) }
    private val gamepad = GamepadRouter()
    private val library by lazy { Library(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android ended the launcher while a game was open: assume it still is.
        library.homePressed()
        setContent {
            ValhallaLauncherTheme {
                ValhallaLauncherApp(power = power, library = library, gamepad = gamepad)
            }
        }
    }

    /** Back from a game, a store or an uninstall: show what is there now. */
    override fun onStart() {
        super.onStart()
        GameSessionService.stop(this)
        lifecycleScope.launch { power.endGame() }
        lifecycleScope.launch { library.refreshApps() }
    }

    /** The Home button, from a game or from another page of the launcher. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) {
            library.homePressed()
            gamepad.onHome()
        }
    }

    override fun onResume() {
        super.onResume()
        library.shown()
    }

    @SuppressLint("RestrictedApi") // false positive on ComponentActivity.dispatchKeyEvent
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        gamepad.route(
            event,
            onBack = { onBackPressedDispatcher.onBackPressed() },
            dispatch = { super.dispatchKeyEvent(it) },
        ) || super.dispatchKeyEvent(event)
}
