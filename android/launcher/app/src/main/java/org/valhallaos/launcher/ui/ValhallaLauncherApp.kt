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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.repeatOnLifecycle
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.Library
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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = lifecycle.coroutineScope
    // Attached to one item of whichever page is showing: the item to start on.
    val pageFocus = remember { FocusRequester() }
    val gamesGrid = rememberLazyGridState()
    val appsGrid = rememberLazyGridState()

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
    val detail = detailId?.let(library::find)

    LaunchedEffect(message) {
        if (message != null) {
            delay(MESSAGE_MS)
            message = null
            replacing = null
        }
    }

    fun showSection(target: Section) {
        section = target
        detailId = null
        query = null
        returnTo = null
        focused = null // cards leaving the screen do not report losing focus
    }

    fun openOptions(item: LibraryItem, card: String) {
        returnTo = card
        detailId = item.id
    }

    fun open(item: LibraryItem, restart: Boolean): Boolean {
        replacing = null // each closing of a game is confirmed on its own
        val emulator = library.preferredEmulator(item.system)
        val still = library.openGame?.takeIf { it.id == item.id && !restart }
        val app = still?.packageName ?: launcher.packageFor(item, emulator)
        val problem = if (still != null && launcher.resume(still.packageName)) null else launcher.launch(item, emulator)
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

    fun play(item: LibraryItem, card: String, restart: Boolean = false) {
        returnTo = card
        val choice = library.power(item)
        val losing = closedBy(item) ?: item.takeIf { restart }
        when {
            losing != null && replacing != item.id -> {
                replacing = item.id
                message = "${losing.title} está aberto e o que não foi salvo será perdido. Aperte de novo para continuar."
            }
            opening -> Unit // A pressed twice
            choice == null || power.isSimulated -> open(item, restart)
            else -> scope.launch {
                opening = true
                try {
                    val warning = power.startGame(item.id, choice)
                    if (!open(item, restart)) {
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
        gamepad.onPreviousSection = { showSection(sections[(section.ordinal + sections.size - 1) % sections.size]) }
        gamepad.onNextSection = { showSection(sections[(section.ordinal + 1) % sections.size]) }
        gamepad.onOptions = { if (detail == null) focused?.let { (item, card) -> openOptions(item, card) } }
        gamepad.onHome = {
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
        scope.launch { message = library.rescan() }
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
    LaunchedEffect(section, detail?.id, query != null, library.loaded, library.games.isEmpty(), homePresses) {
        focusPage()
    }

    // From touch back to the controller. Never steal a focus the D-pad press
    // itself has just placed.
    var hasFocus by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current.inputMode
    LaunchedEffect(inputMode) { if (!hasFocus) focusPage() }

    // Live numbers, only while someone is looking at them.
    LaunchedEffect(section, detail != null) {
        if (section != Section.POWER && detail == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                power.refresh()
                delay(STATUS_MS)
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = ValhallaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .onFocusChanged { hasFocus = it.hasFocus },
        ) {
            TopBar(power.state?.takeUnless { power.isSimulated })
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Rail(section = section, onSelect = ::showSection)
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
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
                        )
                        search != null -> SearchScreen(library, pageFocus, returnTo, search, { query = it }, actions)
                        section == Section.GAMES -> GamesHome(
                            library, filter, { filter = it }, gamesGrid, pageFocus, returnTo, actions,
                            onSetup = { showSection(Section.SETTINGS) },
                        )
                        section == Section.APPS -> AppsHome(library, appsGrid, pageFocus, returnTo, actions)
                        section == Section.POWER -> PowerScreen(power, pageFocus) { choice ->
                            scope.launch { message = power.setGlobal(choice) }
                        }
                        else -> SettingsScreen(
                            library, launcher, pageFocus,
                            onAddFolder = { pick(pickRoms, null) },
                            onRemoveFolder = library::removeFolder,
                            onArtFolder = { pick(pickArt, null) },
                            onRescan = ::rescan,
                            onSystem = { openSettings(Intent(it)) },
                        )
                    }
                }
            }
            message?.let { text ->
                Text(
                    text = text,
                    color = ValhallaColors.Warning,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
                )
            }
            FooterHints(
                confirm = when {
                    detail != null || (query == null && section != Section.GAMES && section != Section.APPS) -> "Selecionar"
                    section == Section.GAMES && query == null -> "Jogar"
                    else -> "Abrir"
                },
                hasOptions = detail == null && focused != null,
            )
        }
    }
}

private const val MESSAGE_MS = 6_000L
private const val STATUS_MS = 2_000L

@Composable
private fun TopBar(state: SupervisorState?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ValhallaColors.Surface)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Valhalla OS", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Spacer(Modifier.weight(1f))
        val mode = state?.let { "${it.active.label}   " }.orEmpty()
        Text(mode + deviceStatus(), color = ValhallaColors.Muted)
    }
}

/** Real battery and clock, updated by the system's own broadcasts. */
@Composable
private fun deviceStatus(): String {
    val context = LocalContext.current
    var battery by remember { mutableStateOf<String?>(null) }
    var clock by remember { mutableStateOf("") }
    DisposableEffect(context) {
        fun tick() {
            clock = DateFormat.getTimeFormat(context).format(Date())
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                tick()
                if (intent.action != Intent.ACTION_BATTERY_CHANGED) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                battery = if (level < 0) null else "${if (plugged) "⚡" else ""}${level * 100 / scale}%"
            }
        }
        tick()
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return listOfNotNull(battery, clock).joinToString("   ")
}

@Composable
private fun Rail(section: Section, onSelect: (Section) -> Unit) {
    Column(
        modifier = Modifier
            .width(148.dp)
            .fillMaxHeight()
            .background(ValhallaColors.Surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section.entries.forEach { entry ->
            val selected = entry == section
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) ValhallaColors.SurfaceVariant else ValhallaColors.Surface,
                        RoundedCornerShape(12.dp),
                    )
                    .gamepadCard(onConfirm = { onSelect(entry) })
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = entry.label,
                    color = if (selected) ValhallaColors.OnSurface else ValhallaColors.Muted,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun FooterHints(confirm: String, hasOptions: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ValhallaColors.Surface)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        listOfNotNull(
            "A  $confirm", "B  Voltar", "X  Opções".takeIf { hasOptions }, "Y  Buscar", "LB/RB  Seções",
        ).forEach {
            Text(it, color = ValhallaColors.Muted)
        }
    }
}
