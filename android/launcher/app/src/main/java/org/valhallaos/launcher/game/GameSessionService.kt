package org.valhallaos.launcher.game

import android.net.wifi.WifiManager
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.valhallaos.launcher.R
import org.valhallaos.launcher.lock.ValhallaApplication
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.ConsoleTools
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.consoleToolsFor
import org.valhallaos.launcher.supervisor.supervisorFor
import kotlin.math.abs

/**
 * Lives while a game opened by the launcher is on screen, and only when one of
 * the tools is in use: the side menu, the panel, turbo, touches or the TV options.
 */
class GameSessionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val tools: ConsoleTools by lazy { consoleToolsFor(this) }
    private val prefs by lazy { GamePrefs.of(this) }
    private val power by lazy { Power(supervisorFor(applicationContext)) }
    private val speakers get() = (application as? ValhallaApplication)?.speakers
    private val displays by lazy { getSystemService(DisplayManager::class.java) }

    private var wifi: WifiManager.WifiLock? = null
    private var gameId = ""
    private var cpu = CpuPlan.NORMAL
    private var screen: Display? = null
    private var windows: WindowManager? = null
    private var hud: TextView? = null
    private var chip: View? = null
    private var editor: TouchEditor? = null
    private var handle: View? = null
    private var panel: GamePanelView? = null
    private var meter: Job? = null
    private var input: Job? = null
    private var gauge: Job? = null
    private val use by lazy { BatteryUse.of(this) }
    private var rotation = -1

    private val turned = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) {
            if (id != Display.DEFAULT_DISPLAY && id == screen?.displayId) stopSelf() // the TV is gone, and its game with it
        }
        override fun onDisplayChanged(id: Int) {
            if (id != screen?.displayId || screen?.rotation == rotation) return
            if (editor == null) applyInput() else closeEditor() // its places were for the other way up
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_EDIT -> openEditor()
            ACTION_HUD -> nextHud()
            else -> begin(intent)
        }
        return START_NOT_STICKY // without the game there is nothing to come back to
    }

    private fun begin(intent: Intent?) {
        ServiceCompat.startForeground(
            this, NOTICE, notice(intent?.getStringExtra(TITLE).orEmpty()),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        starting = false
        if (cancelled) return stopSelf()
        gameId = intent?.getStringExtra(GAME) ?: return stopSelf()
        val tv = tvOf(this)
        val display = tv?.takeIf { prefs.directToTv } ?: displays.getDisplay(Display.DEFAULT_DISPLAY)
        clearWindows()
        screen = display
        windows = overlayContext(display).getSystemService(WindowManager::class.java)
        displays.unregisterDisplayListener(turned)
        displays.registerDisplayListener(turned, Handler(Looper.getMainLooper()))
        applyInput()
        cpu = CpuPlan.entries.getOrElse(intent.getIntExtra(CPU, 0)) { CpuPlan.NORMAL }
        askForGame(intent.getBooleanExtra(DIRECT, false))
        keepWifiAwake(intent.getBooleanExtra(STREAM, false))
        measureBattery()
        showHud()
        showHandle()
        if (intent.getBooleanExtra(EDIT, false)) showChip()
        if (tv != null && prefs.panelOffOnTv && tools.available) {
            scope.launch { tools.panel(on = false)?.let { tell("A tela do Odin continua ligada: $it.") } }
        }
    }

    private fun overlayContext(display: Display): Context {
        val there = createDisplayContext(display)
        return if (Build.VERSION.SDK_INT >= 30) there.createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null) else there
    }

    /** Turbo and touches as saved, for the way the screen is turned now. */
    private fun applyInput() {
        rotation = screen?.rotation ?: 0
        val tuning = prefs.tuning(gameId)
        // The virtual touchscreen belongs to the built-in screen.
        val asked = if (screen?.displayId == Display.DEFAULT_DISPLAY) tuning else tuning.copy(touch = emptyMap(), move = null, look = null)
        if (asked != tuning && tuning.touches > 0) tell("Toques mapeados não funcionam com o jogo direto na TV. Use o espelhamento.")
        val previous = input
        input = scope.launch {
            previous?.cancel()
            previous?.join()
            val plan = asked.plan(rotation)
            if (plan == null) {
                if (tools.available) tools.stopInput()
            } else {
                tools.startInput(plan)?.let { tell("Turbo e toques desligados: $it.") }
            }
        }
    }

    /** On Valhalla OS the plan goes with the mode, and the equalizer is this app's own. */
    private fun askForGame(direct: Boolean) {
        speakers?.direct = direct
        if (!power.isVendor) return
        scope.launch { if (!askForGame(this@GameSessionService, cpu, direct) && cpu != CpuPlan.NORMAL) tell("Ajuste do processador não aplicado: atualize a Ponte.") }
    }

    /** Between two pictures Wi-Fi likes to doze. Android lets go of this by itself while the screen is off. */
    private fun keepWifiAwake(on: Boolean) {
        wifi?.let { if (it.isHeld) it.release() }
        wifi = null
        if (!on) return
        wifi = applicationContext.getSystemService(WifiManager::class.java)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "valhalla:streaming")
            ?.apply { setReferenceCounted(false); acquire() }
    }

    private fun showHud() {
        meter?.cancel()
        hud?.let { windows?.removeView(it) }
        hud = null
        val mode = prefs.tuning(gameId).hud
        if (mode == HudMode.OFF || !Settings.canDrawOverlays(this)) return
        val view = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(0x99000000.toInt())
            textSize = 11f
            val pad = (4 * resources.displayMetrics.density).toInt()
            setPadding(2 * pad, pad, 2 * pad, pad)
        }
        val place = window(LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE)
        place.gravity = Gravity.TOP or Gravity.START
        // Android 12+ stops touches from passing under a more opaque window.
        place.alpha = 0.8f
        windows?.addView(view, place)
        hud = view
        val awake = getSystemService(PowerManager::class.java)
        meter = scope.launch {
            while (true) {
                if (awake.isInteractive) {
                    val text = hudText(mode, tools.meters(), battery())
                    if (view.text.toString() != text) view.text = text
                }
                delay(HUD_MS)
            }
        }
    }

    private fun measureBattery() {
        gauge?.cancel()
        val awake = getSystemService(PowerManager::class.java)
        val gaugeOf = getSystemService(BatteryManager::class.java)
        gauge = scope.launch {
            while (true) {
                val now = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = now?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = now?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val charge = gaugeOf.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                // Near empty the share of the whole is too coarse to tell how big the whole is.
                if (level * 100 >= 10 * scale && charge > 0) {
                    val unplugged = now?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) == 0
                    use.add(gameId, BatteryUse.Reading(SystemClock.elapsedRealtime(), charge, charge * scale / level, unplugged && awake.isInteractive))
                }
                delay(BatteryUse.EVERY_MS)
            }
        }
    }

    private fun nextHud() {
        if (gameId.isEmpty()) return
        val now = prefs.tuning(gameId)
        prefs.setTuning(gameId, now.copy(hud = HudMode.entries[(now.hud.ordinal + 1) % HudMode.entries.size]))
        showHud()
    }

    /** Only on the Odin's own screen: a TV cannot be touched. */
    private fun showHandle() {
        if (handle != null || panel != null || editor != null || !prefs.sideMenu) return
        if (!Settings.canDrawOverlays(this) || screen?.displayId != Display.DEFAULT_DISPLAY) return
        val dp = resources.displayMetrics.density
        val place = window(LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_FOCUSABLE)
        place.width = (22 * dp).toInt()
        place.height = (96 * dp).toInt()
        place.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        // AYN's own Game Assistant has its bar in the middle, on top of ours.
        place.y = (130 * dp).toInt()
        handle = PanelHandle(this, ::openPanel).also { windows?.addView(it, place) }
    }

    /**
     * In focus while it is open, so that Android's "back" closes it instead of
     * reaching the game. Touches outside of it still belong to the game.
     */
    private fun openPanel() {
        if (panel != null || editor != null) return
        handle?.let { windows?.removeView(it) }
        handle = null
        scope.launch { power.refresh() }
        val place = window(LayoutParams.MATCH_PARENT, LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        place.width = (320 * resources.displayMetrics.density).toInt()
        place.gravity = Gravity.END or Gravity.TOP
        panel = GamePanelView(
            this,
            read = { tools.meters().let { GameReading(it, battery(), ram(), it?.cooling.orEmpty().ifEmpty { power.cooling() }) } },
            hud = { prefs.tuning(gameId).hud },
            nextHud = ::nextHud,
            placeTouches = if (tools.available) ::openEditor else null,
            freeMemory = if (power.isVendor) ({ freeMemory(this) }) else null,
            modes = if (power.isSimulated) null else GameModes({ power.state?.active?.mode }, ::setMode),
            close = ::closePanel,
        ).also {
            windows?.addView(it.view, place)
            it.view.requestFocus()
        }
    }

    /** Only for this game: back in the launcher the console's own mode returns. */
    private suspend fun setMode(mode: PowerProfile): String {
        // The rate the game has now, not the console's: 60 Hz would add 45 ms to every button.
        val now = power.state?.active?.refreshHz ?: mode.defaultRefreshHz
        val hz = mode.refreshOrDefault(now)
        val warning = power.startGame(gameId, PowerChoice(mode, hz), cpu)
        return warning ?: if (hz < now) {
            "${mode.label} até sair do jogo. A tela só volta a $now Hz quando você sair."
        } else {
            "${mode.label} até sair do jogo."
        }
    }

    private fun closePanel() {
        dropPanel()
        showHandle()
    }

    private fun dropPanel() {
        panel?.let {
            windows?.removeView(it.view)
            it.end()
        }
        panel = null
    }

    private fun ram(): Ram? {
        val now = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(now)
        return if (now.totalMem > 0) Ram(now.totalMem - now.availMem, now.totalMem) else null
    }

    private fun battery(): Battery? {
        val now = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = now.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = now.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return null
        val charging = now.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val microamps = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val volts = now.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000.0
        // On the charger this current is not what the console uses.
        val watts = if (charging || microamps == Int.MIN_VALUE || microamps == 0) null else abs(microamps / 1e6 * volts)
        val percent = level * 100 / scale
        val left = if (charging) null else use.perHour(gameId)?.let { percent / it }
        return Battery(percent, now.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0, watts, left)
    }

    private fun showChip() {
        if (chip != null) return
        if (!Settings.canDrawOverlays(this)) return tell("Falta a permissão de aparecer sobre os jogos, em Ajustes.")
        val view = Button(this).apply {
            text = getString(R.string.place_touches)
            setOnClickListener { openEditor() }
        }
        val place = window(LayoutParams.WRAP_CONTENT, LayoutParams.FLAG_NOT_FOCUSABLE)
        place.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        windows?.addView(view, place)
        chip = view
    }

    private fun openEditor() {
        if (editor != null || gameId.isEmpty()) return
        if (!Settings.canDrawOverlays(this)) return tell("Falta a permissão de aparecer sobre os jogos, em Ajustes.")
        if (screen?.displayId != Display.DEFAULT_DISPLAY) return tell("Toques só podem ser mapeados na tela do Odin.")
        chip?.let { windows?.removeView(it) }
        chip = null
        dropPanel()
        handle?.let { windows?.removeView(it) }
        handle = null
        rotation = screen?.rotation ?: 0
        val running = input
        input = scope.launch { // the real controller must reach the editor
            running?.cancel()
            running?.join()
            if (tools.available) tools.stopInput()
        }
        val view = TouchEditor(
            this, prefs.tuning(gameId),
            onSave = {
                prefs.setTuning(gameId, it)
                closeEditor()
            },
            onCancel = ::closeEditor,
        )
        windows?.addView(view, window(LayoutParams.MATCH_PARENT, 0))
        view.requestFocus()
        editor = view
    }

    private fun closeEditor() {
        editor?.let { windows?.removeView(it) }
        editor = null
        applyInput()
        showHandle()
    }

    /** Whole screen, cutout and bars included: places are measured on it. */
    private fun window(size: Int, flags: Int) = LayoutParams(
        size, size, LayoutParams.TYPE_APPLICATION_OVERLAY,
        flags or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
            LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else {
            LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private fun clearWindows() {
        meter?.cancel()
        dropPanel()
        listOfNotNull(hud, chip, editor, handle).forEach { windows?.removeView(it) }
        handle = null
        hud = null
        chip = null
        editor = null
    }

    private fun notice(title: String) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_launcher)
        .setContentTitle(title.ifEmpty { getString(R.string.app_name) })
        .setContentText(getString(R.string.game_tools_on))
        .setOngoing(true)
        .addAction(0, getString(R.string.toggle_panel), action(ACTION_HUD))
        .addAction(0, getString(R.string.place_touches), action(ACTION_EDIT))
        .build()

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this, name.hashCode(), Intent(this, GameSessionService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun tell(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        displays.unregisterDisplayListener(turned)
        clearWindows()
        keepWifiAwake(false)
        scope.cancel()
        speakers?.direct = false
        val context = applicationContext
        if (power.isVendor) CoroutineScope(Dispatchers.Main.immediate).launch { askForGame(context, CpuPlan.NORMAL, directSound = false) }
        if (tools.available) {
            CoroutineScope(Dispatchers.Main.immediate).launch { // outlives this service by two short requests
                tools.stopInput()
                tools.panel(on = true)
            }
        }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "game"
        private const val NOTICE = 1
        private const val HUD_MS = 1_000L
        private const val GAME = "game"
        private const val TITLE = "title"
        private const val EDIT = "edit"
        private const val DIRECT = "direct"
        private const val STREAM = "stream"
        private const val CPU = "cpu"
        private const val ACTION_EDIT = "org.valhallaos.launcher.EDIT_TOUCHES"
        private const val ACTION_HUD = "org.valhallaos.launcher.NEXT_PANEL"

        /** Call while the launcher is still on screen. [edit]: offer to place touches. [direct]: sound without the equalizer. [stream]: Wi-Fi stays awake. */
        fun start(context: Context, id: String, title: String, tuning: GameTuning, edit: Boolean, direct: Boolean, cpu: CpuPlan, stream: Boolean = false) {
            val prefs = GamePrefs.of(context)
            val tv = tvOf(context) != null && (prefs.panelOffOnTv || prefs.directToTv)
            val menu = prefs.sideMenu && Settings.canDrawOverlays(context)
            if (tuning.isDefault && !edit && !tv && !menu && !direct) return stop(context)
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.game_tools), NotificationManager.IMPORTANCE_LOW),
            )
            starting = true
            cancelled = false
            ContextCompat.startForegroundService(
                context,
                Intent(context, GameSessionService::class.java).putExtra(GAME, id).putExtra(TITLE, title).putExtra(EDIT, edit)
                    .putExtra(DIRECT, direct).putExtra(CPU, cpu.code).putExtra(STREAM, stream),
            )
        }

        // Android kills an app that stops such a service before it showed its
        // notification, so a stop that comes too early waits for that. Main thread.
        private var starting = false
        private var cancelled = false

        fun stop(context: Context) {
            if (starting) {
                cancelled = true
                return
            }
            context.stopService(Intent(context, GameSessionService::class.java))
        }
    }
}
