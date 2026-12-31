package org.valhallaos.launcher

import org.valhallaos.launcher.lock.SafeStart
import org.valhallaos.launcher.lock.SafeActivity
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.valhallaos.launcher.console.PadTest
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.game.GamePrefs
import org.valhallaos.launcher.game.GameSessionService
import org.valhallaos.launcher.game.tvOf
import org.valhallaos.launcher.lock.ValhallaApplication
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.ScreenLight
import org.valhallaos.launcher.supervisor.StickLights
import org.valhallaos.launcher.supervisor.supervisorFor
import org.valhallaos.launcher.ui.ArtLoader
import org.valhallaos.launcher.ui.GamepadRouter
import org.valhallaos.launcher.ui.ScreenCare
import org.valhallaos.launcher.ui.ValhallaLauncherApp
import org.valhallaos.launcher.ui.isConsole
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme

/**
 * Home activity (HOME/LAUNCHER in the manifest). On Valhalla OS the energy
 * modes are carried out by the system; anywhere else they are a preview.
 */
class MainActivity : ComponentActivity() {

    private val power by lazy { Power(supervisorFor(applicationContext)) }
    private val lights by lazy { StickLights.of(applicationContext) }
    internal val gamepad = GamepadRouter()
    private val care by lazy { ScreenCare.of(this) }
    private var lighting = 0 // the key whose press only lit the page
    private var lightingTouch = false
    private val library by lazy { Library(applicationContext) }
    private var covers: Job? = null
    private var covered = false // by another page, without having stopped
    private var returning: Job? = null
    private val vendorChanges = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            lifecycleScope.launch { power.refresh() }
        }
    }
    private val lightChanges = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            lifecycleScope.launch { lights?.refresh() }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (SafeStart.on) {
            startActivity(Intent(this, SafeActivity::class.java))
            finish()
            return
        }
        closeOthers()
        enableEdgeToEdge()
        // Android ended the launcher while a game was open: assume it still is.
        library.homePressed()
        setContent {
            ValhallaLauncherTheme {
                ValhallaLauncherApp(power = power, library = library, gamepad = gamepad, lights = lights)
            }
        }
    }

    /**
     * Opened by [org.valhallaos.launcher.lock.Updated], this page is an app like
     * any other to Android, and the Home button then opens a second one.
     */
    private fun closeOthers() = getSystemService(ActivityManager::class.java)?.appTasks.orEmpty().forEach { task ->
        try {
            if (task.taskInfo.taskId != taskId && task.taskInfo.baseActivity?.className == javaClass.name) task.finishAndRemoveTask()
        } catch (e: IllegalArgumentException) {
            // it has just closed by itself
        }
    }

    /** Back from a game, a store or an uninstall: show what is there now. */
    override fun onStart() {
        super.onStart()
        front = this
        GameSessionService.stop(this)
        val mem = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java)?.getMemoryInfo(mem)
        ArtLoader.foreground(mem.lowMemory)
        lifecycleScope.launch { power.endGame() }
        // What the person changes in AYN's menu shows up here at once.
        if (power.isVendor) {
            listOf("performance_mode", "fan_mode", "peak_refresh_rate").forEach {
                contentResolver.registerContentObserver(Settings.System.getUriFor(it), false, vendorChanges)
            }
        }
        lights?.let { sticks ->
            StickLights.SETTINGS.forEach {
                contentResolver.registerContentObserver(Settings.System.getUriFor(it), false, lightChanges)
            }
            lifecycleScope.launch { sticks.refresh() }
        }
        (application as? ValhallaApplication)?.screen?.let { lifecycleScope.launch { it.sync(ScreenLight.plugged(this@MainActivity)) } }
        covers = lifecycleScope.launch {
            library.refreshApps()
            library.findCovers()
        }
    }

    override fun onStop() {
        super.onStop()
        covered = false
        contentResolver.unregisterContentObserver(vendorChanges)
        contentResolver.unregisterContentObserver(lightChanges)
        covers?.cancel() // nothing is fetched behind a game
        if (front !== this) return // another one has already taken over
        front = null
        ArtLoader.background()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> ArtLoader.background()
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> ArtLoader.pressure()
        }
    }

    /** The Home button, from a game or from another page of the launcher. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) && !PadTest.homePressed(this)) {
            library.homePressed()
            gamepad.onHome()
        }
    }

    /** The launcher draws its own clock and battery; a swipe brings Android's back. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        // Back from a game played by touch: something is selected before the first press, which was lost.
        if (isConsole(this)) window.decorView.post { gamepad.onWake() }
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(if (isConsole(this@MainActivity)) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.statusBars())
        }
    }

    override fun onResume() {
        super.onResume()
        library.shown()
        lifecycleScope.launch { library.forgetClosedGame() }
        care.start()
        if (covered) quickReturn()
        covered = false
    }

    override fun onPause() {
        super.onPause()
        covered = true
        care.stop()
        returning?.cancel()
    }

    /**
     * Home pressed in the first second of a game: this page never stopped, so
     * [onStart] does not come and the console stayed in Ultra (Odin, 28/12/2026).
     * Waits a little, because an emulator may show it for a moment between two
     * pages of its own. A game on the TV goes on.
     */
    private fun quickReturn() {
        val launches = power.launches
        returning = lifecycleScope.launch {
            delay(QUICK_RETURN_MS)
            val onTv = GamePrefs.of(this@MainActivity).directToTv && tvOf(this@MainActivity) != null
            if (launches != power.launches || onTv) return@launch
            GameSessionService.stop(this@MainActivity)
            power.endGame()
        }
    }

    @SuppressLint("RestrictedApi") // false positive on ComponentActivity.dispatchKeyEvent
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val lit = care.touched()
        if (lit && event.action == KeyEvent.ACTION_DOWN && event.keyCode !in VOLUME) lighting = event.keyCode
        if (lighting != 0 && event.keyCode == lighting) {
            if (event.action == KeyEvent.ACTION_UP) lighting = 0
            return true
        }
        return gamepad.route(
            event,
            onBack = { onBackPressedDispatcher.onBackPressed() },
            dispatch = { super.dispatchKeyEvent(it) },
        ) || super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val lit = care.touched()
        if (event.actionMasked == MotionEvent.ACTION_DOWN) lightingTouch = lit
        return lightingTouch || super.dispatchTouchEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK) && event.actionMasked == MotionEvent.ACTION_MOVE) {
            gamepad.triggers(
                maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)),
            )
        }
        return super.dispatchGenericMotionEvent(event)
    }

    /** The sticks. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        care.touched()
    }

    private companion object {
        @SuppressLint("StaticFieldLeak") // only between onStart and onStop
        var front: MainActivity? = null
        const val QUICK_RETURN_MS = 700L
        val VOLUME = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
    }
}
