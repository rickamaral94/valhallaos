package org.valhallaos.launcher

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.supervisor.StubSupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorClient
import org.valhallaos.launcher.ui.GamepadRouter
import org.valhallaos.launcher.ui.ValhallaLauncherApp
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme

/**
 * Home activity (HOME/LAUNCHER in the manifest). Skeleton wiring: the
 * supervisor is the safe in-memory stub; replacing it with the real
 * Binder/AIDL client is a one-line change here and no UI change.
 */
class MainActivity : ComponentActivity() {

    private val supervisor: SupervisorClient = StubSupervisorClient()
    private val gamepad = GamepadRouter()
    private val library by lazy { Library(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ValhallaLauncherTheme {
                ValhallaLauncherApp(supervisor = supervisor, library = library, gamepad = gamepad)
            }
        }
    }

    /** Coming back from a store or an uninstall: show what is there now. */
    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { library.refreshApps() }
    }

    @SuppressLint("RestrictedApi") // false positive on ComponentActivity.dispatchKeyEvent
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        gamepad.route(
            event,
            onBack = { onBackPressedDispatcher.onBackPressed() },
            dispatch = { super.dispatchKeyEvent(it) },
        ) || super.dispatchKeyEvent(event)
}
