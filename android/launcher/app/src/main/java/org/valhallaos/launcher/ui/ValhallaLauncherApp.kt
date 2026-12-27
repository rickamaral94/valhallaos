package org.valhallaos.launcher.ui

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.repeatOnLifecycle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.game.GamePrefs
import org.valhallaos.launcher.game.GameSessionService
import org.valhallaos.launcher.game.tvOf
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.ui.theme.ValhallaColors

enum class Section(val label: String) {
    GAMES("Jogos"), APPS("Aplicativos"), POWER("Energia"), SETTINGS("Ajustes")
}

/**
 * Console shell: top status bar, section rail and the library. A plays, X
 * opens an item's options, Y searches, B goes back. Energy modes are asked of
 * the system through [Power].
 */
@Composable
fun ValhallaLauncherApp(
    power: Power,
    library: Library,
    gamepad: GamepadRouter = remember { GamepadRouter() },
) {
    val context = LocalContext.current
    val launcher = remember { GameLauncher(context) }
    val tools = remember { GamePrefs.of(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = lifecycle.coroutineScope
    // Attached to one item of whichever page is showing: the item to start on.
    val pageFocus = remember { FocusRequester() }
    val gamesGrid = rememberLazyGridState()
    val appsGrid = rememberLazyGridState()

    var panel by remember { mutableStateOf(false) }
    fun setPanel(open: Boolean) {
        panel = open
        gamepad.panelOpen = open
    }
    var section by remember { mutableStateOf(Section.GAMES) }
    var filter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf<String?>(null) } // non-null: searching
    var detailId by remember { mutableStateOf<String?>(null) }
    var focused by remember { mutableStateOf<Pair<LibraryItem, String>?>(null) }
    var returnTo by remember { mutableStateOf<String?>(null) } // card that gets the focus on B
    var opening by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var replacing by remember { mutableStateOf<String?>(null) } // asked before closing the open game
    var homePresses by remember { mutableIntStateOf(0) }
    var wakes by remember { mutableIntStateOf(0) }
    val detail = detailId?.let(library::find)

    LaunchedEffect(message) {
        if (message != null) {
            delay(MESSAGE_MS)
            message = null
            replacing = null
        }
    }

    /** A notice belongs to the page it was given on, and so does its "press again". */
    fun dismissNotice() {
        message = null
        replacing = null
    }

    fun showSection(target: Section) {
        dismissNotice()
        section = target
        detailId = null
        query = null
        returnTo = null
        focused = null // cards leaving the screen do not report losing focus
    }

    fun openOptions(item: LibraryItem, card: String) {
        dismissNotice()
        returnTo = card
        detailId = item.id
    }

    fun open(item: LibraryItem, restart: Boolean, editTouches: Boolean): Boolean {
        replacing = null // each closing of a game is confirmed on its own
        val emulator = library.preferredEmulator(item.system)
        val still = library.openGame?.takeIf { it.id == item.id && !restart }
        val app = still?.packageName ?: launcher.packageFor(item, emulator)
        // Before the game covers the launcher: Android only lets a visible app start it.
        if (item.isGame) GameSessionService.start(context, item.id, item.title, tools.tuning(item.id), editTouches)
        val tv = if (item.isGame && tools.directToTv) tvOf(context)?.displayId else null
        val problem = when {
            still == null -> launcher.launch(item, emulator, tv)
            launcher.resume(still.packageName) -> null
            item.packageName != null -> launcher.launch(item, emulator, tv)
            else -> "Não foi possível retomar. Para reiniciar, aperte X e escolha Começar de novo."
        }
        if (problem != null) GameSessionService.stop(context)
        message = problem
        if (problem == null) {
            if (app != null) library.markOpened(item, app)
            if (item.isGame) library.markPlayed(item)
        }
        return problem == null
    }

    /** The open game that opening [item] would close, if any. */
    fun closedBy(item: LibraryItem): LibraryItem? = library.openGame
        ?.takeIf { it.id != item.id && item.packageName == null }
        ?.takeIf { it.packageName == launcher.packageFor(item, library.preferredEmulator(item.system)) }
        ?.let { library.find(it.id) }

    fun play(item: LibraryItem, card: String, restart: Boolean = false, editTouches: Boolean = false) {
        returnTo = card
        library.forgetDeadGame()
        val choice = library.power(item)
        val losing = closedBy(item) ?: item.takeIf { restart }
        when {
            losing != null && replacing != item.id -> {
                replacing = item.id
                message = "${losing.title} está aberto e o que não foi salvo será perdido. Aperte de novo para continuar."
            }
            opening -> Unit // A pressed twice
            choice == null || power.isSimulated -> open(item, restart, editTouches)
            else -> scope.launch {
                opening = true
                try {
                    val warning = power.startGame(item.id, choice)
                    if (!open(item, restart, editTouches)) {
                        power.endGame()
                    } else if (warning != null) {
                        // The game is already covering the launcher.
                        Toast.makeText(context, warning, Toast.LENGTH_LONG).show()
                    }
                } finally {
                    opening = false
                }
            }
        }
    }

    val actions = ItemActions(
        onPlay = { item, card -> play(item, card) },
        onOptions = ::openOptions,
        onFocus = { item, card, hasFocus ->
            if (hasFocus) focused = item to card else if (focused?.second == card) focused = null
        },
    )

    SideEffect {
        val sections = Section.entries
        gamepad.onPanel = { setPanel(!panel) }
        gamepad.onPreviousSection = { showSection(sections[(section.ordinal + sections.size - 1) % sections.size]) }
        gamepad.onNextSection = { showSection(sections[(section.ordinal + 1) % sections.size]) }
        gamepad.onOptions = { if (detail == null) focused?.let { (item, card) -> openOptions(item, card) } }
        gamepad.onHome = {
            setPanel(false)
            showSection(Section.GAMES)
            filter = null
            homePresses++
        }
        gamepad.onSearch = {
            if (query == null) {
                detailId = null
                returnTo = null
                focused = null
                query = ""
            }
        }
    }
    // Always enabled: on a home screen, B at the root must not close it.
    BackHandler {
        when {
            panel -> setPanel(false)
            detailId != null -> detailId = null
            query != null -> {
                query = null
                returnTo = null
                focused = null
            }
            section != Section.GAMES -> showSection(Section.GAMES)
            else -> filter = null
        }
    }

    fun rescan() {
        scope.launch {
            message = library.rescan()
            library.findCovers()?.let { message = it }
        }
    }
    val pickRoms = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            library.addFolder(uri)
            rescan()
        }
    }
    val pickArt = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            library.chooseArtFolder(uri)
            rescan()
        }
    }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) detail?.let { library.setCover(it, uri) }
    }
    fun <T> pick(request: ActivityResultLauncher<T>, input: T) = try {
        request.launch(input)
    } catch (e: ActivityNotFoundException) {
        message = "O seletor de arquivos do Android não está disponível."
    }

    fun openSettings(intent: Intent) = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        message = "Este aparelho não tem essa tela de configuração."
    }

    /** AYN's own page on its stock firmware, Android's display page elsewhere. */
    fun openVendorSettings() = try {
        context.startActivity(
            Intent().setClassName("com.odin.settings", "com.ro.settings.activity.MainSettingsActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: ActivityNotFoundException) {
        openSettings(Intent(Settings.ACTION_DISPLAY_SETTINGS))
    } catch (e: SecurityException) {
        openSettings(Intent(Settings.ACTION_DISPLAY_SETTINGS))
    }

    // Lazy grids create their cards during layout, a frame or more later;
    // requestFocus() throws until the card exists.
    suspend fun focusPage() {
        if (returnTo == null) { // starting on the first item, so it must be on screen
            gamesGrid.requestScrollToItem(0)
            appsGrid.requestScrollToItem(0)
        }
        for (attempt in 1..10) {
            withFrameNanos { }
            if (runCatching { pageFocus.requestFocus() }.isSuccess) break
        }
    }

    // Each page change removes the focused card: without this the controller
    // would have nothing selected.
    LaunchedEffect(section, detail?.id, query != null, library.loaded, library.games.isEmpty(), homePresses, wakes) {
        focusPage()
    }

    // From touch back to the controller. Never steal a focus the D-pad press
    // itself has just placed.
    var hasFocus by remember { mutableStateOf(false) }
    val inputModes = LocalInputModeManager.current
    val inputMode = inputModes.inputMode
    SideEffect {
        gamepad.onWake = {
            val touching = inputModes.inputMode == InputMode.Touch
            if (touching) {
                inputModes.requestInputMode(InputMode.Keyboard)
                wakes++
            }
            touching
        }
    }
    LaunchedEffect(inputMode) { if (!hasFocus) focusPage() }

    // Live numbers, only while someone is looking at them.
    LaunchedEffect(section, detail != null, panel) {
        if (panel) return@LaunchedEffect
        if (section != Section.POWER && detail == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                power.refresh()
                delay(STATUS_MS)
            }
        }
    }

    // The light stays while the focus is on something without a picture.
    var lit by remember { mutableStateOf<LibraryItem?>(null) }
    val wanted = detail ?: focused?.first
    LaunchedEffect(wanted, section) {
        delay(LIGHT_DELAY_MS) // not one light per card while the stick is held
        if (wanted != null) lit = wanted else if (section == Section.POWER || section == Section.SETTINGS) lit = null
    }

    Surface(modifier = Modifier.fillMaxSize(), color = ValhallaColors.Background) {
        Backdrop(lit)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .onFocusChanged { hasFocus = it.hasFocus },
        ) {
            TopBar(section, ::showSection, power.state?.takeUnless { power.isSimulated })
            val page = detail?.id ?: if (query != null) "search" else section.name
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.fillMaxSize().pageEntrance(page)) {
                    val search = query
                    when {
                        detail != null -> DetailScreen(
                            item = detail,
                            favorite = detail.id in library.favorites,
                            pageFocus = pageFocus,
                            saved = library.power(detail),
                            power = power,
                            onPlay = { play(detail, returnTo ?: detail.id) },
                            isOpen = library.openGame?.id == detail.id,
                            onRestart = { play(detail, returnTo ?: detail.id, restart = true) },
                            onAppInfo = {
                                openSettings(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", detail.packageName, null),
                                    ),
                                )
                            },
                            onFavorite = { library.toggleFavorite(detail) },
                            onCover = { pick(pickCover, arrayOf("image/*")) },
                            onIsGame = { library.setIsGame(detail, it) },
                            onPower = { choice ->
                                library.setPower(detail, choice)
                                val what = choice?.let { "Salvo: ${it.label} neste jogo." }
                                    ?: "Este jogo segue o modo do console."
                                message = if (power.isSimulated) "$what Só tem efeito na ROM Valhalla." else what
                            },
                            onMessage = { message = it },
                            tuning = tools.tuning(detail.id),
                            onTuning = { tools.setTuning(detail.id, it) },
                            onEditTouches = { play(detail, returnTo ?: detail.id, editTouches = true) },
                        )
                        search != null -> SearchScreen(library, pageFocus, returnTo, search, { query = it }, actions)
                        section == Section.GAMES -> GamesHome(
                            library, filter, { filter = it }, gamesGrid, pageFocus, returnTo, actions,
                            onSetup = { showSection(Section.SETTINGS) },
                        )
                        section == Section.APPS -> AppsHome(library, appsGrid, pageFocus, returnTo, actions)
                        section == Section.POWER -> PowerScreen(
                            power, pageFocus,
                            onChoice = { choice -> scope.launch { message = power.setGlobal(choice) } },
                            onFanCurve = { curve -> scope.launch { message = power.setFanCurve(curve) } },
                            onVendorSettings = ::openVendorSettings,
                        )
                        else -> SettingsScreen(
                            library, launcher, pageFocus,
                            onAddFolder = { pick(pickRoms, null) },
                            onRemoveFolder = library::removeFolder,
                            onArtFolder = { pick(pickArt, null) },
                            onRescan = ::rescan,
                            onFindCovers = { scope.launch { message = library.findCovers(again = true) ?: message } },
                            onSystem = { openSettings(Intent(it)) },
                            tools = tools,
                            onOverlayPermission = {
                                openSettings(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)),
                                )
                            },
                        )
                    }
                }
                message?.let { text ->
                    Text(
                        text = text,
                        color = ValhallaColors.OnSurface,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = PAGE_MARGIN, vertical = 10.dp)
                            .background(Color(0xFF2B3242), RoundedCornerShape(14.dp))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            FooterHints(
                confirm = when {
                    detail != null || (query == null && section != Section.GAMES && section != Section.APPS) -> "Selecionar"
                    section == Section.GAMES && query == null -> "Jogar"
                    else -> "Abrir"
                },
                hasOptions = detail == null && focused != null,
                openPanel = { setPanel(true) },
            )
        }
        PerformanceDrawer(panel, power, ::setPanel)
    }
}

private const val MESSAGE_MS = 6_000L
private const val STATUS_MS = 2_000L
private const val LIGHT_DELAY_MS = 150L

/** The screen takes the light of the selected game, as in a dark room. */
@Composable
private fun Backdrop(item: LibraryItem?) {
    Crossfade(item, animationSpec = tween(450), label = "backdrop") { shown ->
        if (shown != null) {
            val art = rememberArtwork(shown)
            if (shown.isGame && art == null) {
                Fjord(tintFor(shown, null).main)
            } else {
                ArtLight(shown, art, Modifier.fillMaxSize(), alpha = 0.62f)
            }
        } else {
            Fjord(Color(0xFF4EDAC6))
        }
    }
    Box(Modifier.fillMaxSize().background(BACKDROP_SHADE))
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
        0f to Color(0x65041120), .62f to Color.Transparent, 1f to Color(0x50031220))))
}

private val BACKDROP_SHADE = Brush.verticalGradient(
    0f to SCRIM.copy(alpha = 0.45f), 0.55f to SCRIM.copy(alpha = 0.72f), 1f to SCRIM.copy(alpha = 0.96f),
)

/** A new page slides in a few pixels. */
@Composable
private fun Modifier.pageEntrance(page: String): Modifier {
    val shown = remember(page) { Animatable(0f) }
    LaunchedEffect(shown) { shown.animateTo(1f, tween(220)) }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1f - shown.value) * 14.dp.toPx()
    }.drawWithContent {
        // Scrolled content fades out instead of being cut. The layer keeps the
        // fade from also erasing the backdrop.
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(Offset.Zero, size), Paint())
        drawContent()
        val top = 12.dp.toPx() / size.height
        val bottom = 1f - 26.dp.toPx() / size.height
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, top to Color.Black, bottom to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
        canvas.restore()
    }
}

@Composable
private fun TopBar(section: Section, onSelect: (Section) -> Unit, state: SupervisorState?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_MARGIN - 6.dp).padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Key("LB")
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Section.entries.forEach { entry -> Tab(entry.label, entry == section) { onSelect(entry) } }
        }
        Key("RB")
        Spacer(Modifier.weight(1f))
        if (state != null) Text(state.active.label, color = ValhallaColors.Muted, fontSize = 14.sp)
        DeviceStatus()
    }
}

@Composable
private fun Tab(label: String, selected: Boolean, onSelect: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Column(
        modifier = Modifier
            .background(if (focused) Color.White else Color.Transparent, CircleShape)
            .padClickable(interactionSource, onSelect)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            fontSize = 17.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = when {
                focused -> ValhallaColors.Background
                selected -> Color.White
                else -> ValhallaColors.Muted
            },
        )
        Box(
            Modifier.padding(top = 2.dp).size(32.dp, 3.dp)
                .background(if (selected && !focused) Ice else Color.Transparent, CircleShape),
        )
    }
}

/** A controller button, drawn. */
@Composable
private fun Key(name: String, color: Color = ValhallaColors.OnSurface) {
    Text(
        name,
        color = color,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .background(Color(0x24FFFFFF), CircleShape)
            .widthIn(min = 22.dp)
            .padding(horizontal = if (name.length > 1) 8.dp else 0.dp, vertical = 4.dp),
    )
}

/** Real battery and clock, updated by the system's own broadcasts. */
@Composable
private fun DeviceStatus() = DeviceStatus { level, charging, now ->
    if (level != null) {
        Text("$level%", color = ValhallaColors.OnSurface, fontSize = 14.sp, modifier = Modifier.padding(start = 18.dp, end = 6.dp))
        BatteryIcon(level, charging)
    }
    Text(
        DateFormat.getTimeFormat(LocalContext.current).format(now),
        color = ValhallaColors.OnSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 18.dp),
    )
}

/** The same, large, for the lock screen. */
@Composable
internal fun LockClock() = DeviceStatus { level, charging, now ->
    val context = LocalContext.current
    Text(
        DateFormat.getTimeFormat(context).format(now),
        color = Color.White, fontSize = 92.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold,
    )
    Text(
        DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString()
            .replaceFirstChar { it.uppercase() },
        color = ValhallaColors.OnSurface, fontSize = 20.sp, lineHeight = 26.sp,
    )
    if (level != null) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BatteryIcon(level, charging)
            Text("$level%" + if (charging) " · carregando" else "", color = ValhallaColors.Muted, fontSize = 15.sp)
        }
    }
}

@Composable
private fun DeviceStatus(content: @Composable (level: Int?, charging: Boolean, now: Date) -> Unit) {
    val context = LocalContext.current
    var battery by remember { mutableStateOf<Int?>(null) }
    var charging by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Date()) }
    DisposableEffect(context) {
        fun tick() {
            now = Date()
        }
        fun read(intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            battery = if (level < 0) null else level * 100 / scale
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                tick()
                if (intent.action == Intent.ACTION_BATTERY_CHANGED) read(intent)
            }
        }
        tick()
        // The last known level, now: the first broadcast can take minutes.
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::read)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    content(battery, charging, now)
}

@Composable
private fun BatteryIcon(level: Int, charging: Boolean) {
    val color = when {
        charging -> ValhallaColors.PlayBright
        level <= 15 -> ValhallaColors.Warning
        else -> ValhallaColors.OnSurface
    }
    Canvas(Modifier.size(25.dp, 12.dp)) {
        val body = Size(size.width - 3.dp.toPx(), size.height)
        val line = 1.5.dp.toPx()
        val inset = 3.dp.toPx()
        drawRoundRect(color, Offset(line / 2, line / 2), Size(body.width - line, body.height - line), CornerRadius(3.dp.toPx()), Stroke(line))
        drawRoundRect(
            color, Offset(inset, inset),
            Size((body.width - 2 * inset) * level / 100f, body.height - 2 * inset), CornerRadius(1.dp.toPx()),
        )
        drawRoundRect(color, Offset(body.width + 1.dp.toPx(), size.height * 0.3f), Size(2.dp.toPx(), size.height * 0.4f), CornerRadius(1.dp.toPx()))
    }
}

@Composable
private fun FooterHints(confirm: String, hasOptions: Boolean, openPanel: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.End),
    ) {
        PanelShortcut(openPanel)
        Spacer(Modifier.weight(1f))
        Hint("Y", Color(0xFFFFD43B), "Buscar")
        if (hasOptions) Hint("X", Color(0xFF74B9FF), "Opções")
        Hint("B", Color(0xFFFF7B7B), "Voltar")
        Hint("A", Color(0xFF69DB7C), confirm)
    }
}

@Composable
internal fun Hint(button: String, color: Color, action: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Key(button, color)
        Text(action, color = ValhallaColors.OnSurface, fontSize = 13.sp)
    }
}
