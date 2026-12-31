package org.valhallaos.launcher.ui

import android.accounts.AccountManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.console.FirstRun
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.HeavyGames
import org.valhallaos.launcher.data.Streams
import org.valhallaos.launcher.data.timed
import org.valhallaos.launcher.data.KnownPresets
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.RomSystem
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.game.BatteryUse
import org.valhallaos.launcher.game.GamePrefs
import org.valhallaos.launcher.game.GameSessionService
import org.valhallaos.launcher.game.makeRoom
import org.valhallaos.launcher.game.tvOf
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.LightMode
import org.valhallaos.launcher.supervisor.Power
import org.valhallaos.launcher.supervisor.StickLights
import org.valhallaos.launcher.ui.theme.LocalAccent
import org.valhallaos.launcher.ui.theme.ValhallaColors

enum class Section { HOME, LIBRARY, APPS, POWER, SETTINGS }

/**
 * Console shell: the page, the side menu (Start), the performance panel (R3)
 * and the questions that open on top. A plays, X opens an item's options, Y
 * searches, B goes back, LB and RB change the page's tab. Energy modes are
 * asked of the system through [Power].
 */
@Composable
fun ValhallaLauncherApp(
    power: Power,
    library: Library,
    gamepad: GamepadRouter = remember { GamepadRouter() },
    lights: StickLights? = null,
) {
    val context = LocalContext.current
    val launcher = remember { GameLauncher(context) }
    val tools = remember { GamePrefs.of(context) }
    val care = remember { ScreenCare.of(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = lifecycle.coroutineScope
    // Attached to one item of whichever page is showing: the item to start on.
    val pageFocus = remember { FocusRequester() }
    val rates = screenRates()
    val gamesGrid = rememberLazyGridState()
    val appsGrid = rememberLazyGridState()
    val letters = remember { LetterJump() }

    var panel by remember { mutableStateOf(false) }
    fun setPanel(open: Boolean) {
        panel = open
        gamepad.panelOpen = open
    }
    // The panel's one button: it shows the next mode at once and asks for it when the presses stop,
    // because AYN's service takes 1.6 s for each change and would go through all of them.
    var picked by remember { mutableStateOf<PowerProfile?>(null) }
    var picking by remember { mutableStateOf<Job?>(null) }
    var pickProblem by remember { mutableStateOf<String?>(null) }
    fun nextMode() {
        val base = power.state?.global ?: return
        if (power.isSimulated) return
        val next = power.globalModes().after(picked ?: base.mode)
        picked = next
        pickProblem = null
        picking?.cancel()
        picking = scope.launch {
            delay(PICK_DELAY_MS)
            withContext(NonCancellable) {
                if (next != base.mode) {
                    val told = power.setGlobal(base.to(next, rates))
                    if (power.state?.global?.mode != next || power.problem != null) pickProblem = told
                }
            }
            if (picked == next) picked = null
        }
    }
    var section by remember { mutableStateOf(Section.HOME) }
    var homeTab by remember { mutableStateOf(if (library.favorites.isEmpty()) HomeTab.PLATFORMS else HomeTab.FAVORITES) }
    var libraryTab by remember { mutableStateOf(LibraryTab.ALL) }
    var platform by remember { mutableStateOf<String?>(null) } // one console's games, in the library
    var settingsTab by remember { mutableStateOf(if (isConsole(context)) SettingsTab.WIFI else SettingsTab.GAMES) }
    var query by remember { mutableStateOf<String?>(null) } // non-null: searching
    var detailId by remember { mutableStateOf<String?>(null) }
    var group by remember(detailId) { mutableStateOf<DetailGroup?>(null) } // a page of that game
    var cameFrom by remember(detailId) { mutableStateOf<DetailGroup?>(null) } // its row gets the focus on B
    var focused by remember { mutableStateOf<Pair<LibraryItem, String>?>(null) }
    var returnTo by remember { mutableStateOf<String?>(null) } // card that gets the focus on B
    var opening by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf<Question?>(null) }
    var cursor by remember { mutableIntStateOf(0) } // in the question, or else in the menu
    var homePresses by remember { mutableIntStateOf(0) }
    var wakes by remember { mutableIntStateOf(0) }
    val detail = detailId?.let(library::find)
    val firstRun = remember { FirstRun(context.applicationContext).also { if (isConsole(context)) it.begin() } }
    val welcome = firstRun.pending
    var welcomeWifi by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        if (message != null) {
            delay(MESSAGE_MS)
            message = null
        }
    }

    fun ask(next: Question) {
        cursor = next.start
        question = next
    }

    fun answer(index: Int) {
        val chosen = question?.choices?.getOrNull(index) ?: return
        question = null // first: the answer may ask something else
        chosen.pick()
    }

    fun showSection(target: Section) {
        message = null // a notice belongs to the page it was given on
        // Cards leaving the screen do not report losing focus; the ones that stay do not report it again.
        if (target != section || platform != null || detailId != null || query != null) focused = null
        section = target
        platform = null
        detailId = null
        query = null
        returnTo = null
    }

    fun showLibrary(tab: LibraryTab, only: String? = null) {
        showSection(Section.LIBRARY)
        if (tab != libraryTab || only != null) focused = null
        libraryTab = tab
        platform = only
    }

    fun goTo(entry: MenuEntry) {
        menu = false
        when (entry) {
            MenuEntry.HOME -> showSection(Section.HOME)
            MenuEntry.LIBRARY -> showLibrary(LibraryTab.ALL)
            MenuEntry.APPS -> showSection(Section.APPS)
            MenuEntry.FAVORITES -> showLibrary(LibraryTab.FAVORITES)
            MenuEntry.POWER -> showSection(Section.POWER)
            MenuEntry.SETTINGS -> showSection(Section.SETTINGS)
        }
    }

    fun openMenu() {
        if (welcome) return
        question = null
        cursor = when (section) {
            Section.HOME -> MenuEntry.HOME
            Section.LIBRARY -> if (libraryTab == LibraryTab.FAVORITES) MenuEntry.FAVORITES else MenuEntry.LIBRARY
            Section.APPS -> MenuEntry.APPS
            Section.POWER -> MenuEntry.POWER
            Section.SETTINGS -> MenuEntry.SETTINGS
        }.ordinal
        menu = true
    }

    /** LB and RB: the tabs of whichever page is showing. */
    fun turnTab(step: Int) {
        if (welcome || detailId != null || query != null) return
        // Side by side, the tabs stop at the ends: going round, LB on the first one jumped to
        // the right. The subjects of the settings, one under the other, do go round.
        fun <T> List<T>.beside(now: T) = getOrNull(indexOf(now) + step)
        val tabs = libraryTabs(library, libraryTab)
        if (section == Section.HOME && HomeTab.entries.beside(homeTab) == null) return
        if (section == Section.LIBRARY && tabs.beside(libraryTab) == null) return
        message = null
        returnTo = null
        when (section) {
            Section.HOME -> homeTab = HomeTab.entries.beside(homeTab) ?: homeTab
            Section.LIBRARY -> {
                platform = null
                focused = null
                libraryTab = tabs.beside(libraryTab) ?: libraryTab
            }
            Section.SETTINGS -> settingsTab = settingsTabs(lights, isConsole(context)).let { it[(it.indexOf(settingsTab) + step).mod(it.size)] }
            Section.APPS, Section.POWER -> Unit
        }
    }

    fun openOptions(item: LibraryItem, card: String) {
        message = null
        returnTo = card
        detailId = item.id
    }

    fun cpuFor(item: LibraryItem) = tools.tuning(item.id).cpu ?: HeavyGames.cpuFor(item)

    fun open(item: LibraryItem, restart: Boolean, editTouches: Boolean, mode: PowerProfile? = power.state?.active?.mode): Boolean {
        power.launches++
        val emulator = library.preferredEmulator(item.system)
        val still = library.openGame?.takeIf { it.id == item.id && !restart }
        val app = still?.packageName ?: launcher.packageFor(item, emulator)
        // Before the game covers the launcher: Android only lets a visible app start it.
        val stream = Streams.isStream(item)
        if (item.isGame || stream) GameSessionService.start(
            context, item.id, item.title, tools.tuning(item.id), editTouches,
            direct = stream || HeavyGames.isHeavy(item), cpu = cpuFor(item), stream = stream,
        )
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
            if (stream) Streams.wifiWarning(context)?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
            // The game keeps this colour: nothing is written while it runs.
            val color = when (lights?.mode) {
                LightMode.GAME -> tintFor(item, ArtLoader.cached(item)).main
                LightMode.POWER -> mode?.let(::colorOf)
                else -> null
            }
            if (color != null) scope.launch { lights?.paint(ledOf(color)) }
        }
        return problem == null
    }

    /** For a heavy game or a stream without a mode of its own. */
    fun automatic(item: LibraryItem): PowerChoice? =
        if (power.isSimulated) null else if (Streams.isStream(item)) Streams.MODE else HeavyGames.modeFor(item)

    /** The open game that opening [item] would close, if any. */
    fun closedBy(item: LibraryItem): LibraryItem? = library.openGame
        ?.takeIf { it.id != item.id && (item.packageName == null || item.shortcut != null) }
        ?.takeIf { it.packageName == launcher.packageFor(item, library.preferredEmulator(item.system)) }
        ?.let { library.find(it.id) }

    /** [sure]: the person already accepted losing what the open game has not saved. */
    fun play(item: LibraryItem, card: String, restart: Boolean = false, editTouches: Boolean = false, sure: Boolean = false) {
        returnTo = card
        library.forgetDeadGame()
        val choice = library.power(item) ?: automatic(item)
        val losing = closedBy(item) ?: item.takeIf { restart }
        when {
            losing != null && !sure -> ask(
                Question(
                    if (restart) "Começar de novo?" else "Fechar ${losing.title}?",
                    "${losing.title} está aberto. O que você não salvou no jogo será perdido.",
                    listOf(
                        Choice("Voltar ao jogo") { play(losing, card) },
                        Choice(if (restart) "Começar de novo" else "Abrir ${item.title}") {
                            play(item, card, restart, editTouches, sure = true)
                        },
                    ),
                ),
            )
            opening -> Unit // A pressed twice
            choice == null || power.isSimulated -> open(item, restart, editTouches)
            else -> scope.launch {
                opening = true
                // Not when going back to a game that is already open.
                val room = if (power.isVendor && HeavyGames.isHeavy(item) && (restart || library.openGame?.id != item.id)) {
                    message = "Preparando ${item.title}…"
                    val app = launcher.packageFor(item, library.preferredEmulator(item.system))
                    launch { timed("limpeza de memória") { makeRoom(context, setOfNotNull(app, library.openGame?.packageName)) } }
                } else {
                    null
                }
                val warning = power.openWith(item.id, choice, room, cpuFor(item)) {
                    // From here on another game may be asked for; its mode waits for this one's.
                    opening = false
                    open(item, restart, editTouches, choice.mode)
                }
                // The game is already covering the launcher.
                if (warning != null) Toast.makeText(context, warning, Toast.LENGTH_LONG).show()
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
        gamepad.onPanel = { setPanel(!panel) }
        gamepad.onPanelConfirm = ::nextMode
        gamepad.onMenu = { if (menu) menu = false else openMenu() }
        gamepad.modal = { menu || question != null }
        gamepad.onModalMove = { step -> cursor = (cursor + step).mod(question?.choices?.size ?: MenuEntry.entries.size) }
        gamepad.onModalConfirm = { if (question != null) answer(cursor) else goTo(MenuEntry.entries[cursor]) }
        gamepad.onPreviousSection = { turnTab(-1) }
        gamepad.onNextSection = { turnTab(1) }
        gamepad.onLetter = { step -> letters.go(step) }
        gamepad.onOptions = {
            if (detail == null) focused?.let { (item, card) -> openOptions(item, card) } ?: run { query = query?.dropLast(1) }
        }
        gamepad.onHome = {
            setPanel(false)
            menu = false
            question = null
            showSection(Section.HOME)
            homePresses++
        }
        gamepad.onSearch = {
            if (query == null && !welcome) {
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
            question != null -> question = null
            menu -> menu = false
            welcome -> welcomeWifi = false
            group != null -> group = null
            detailId != null -> detailId = null
            query != null -> {
                query = null
                returnTo = null
                focused = null
            }
            platform != null -> {
                returnTo = platform?.let(::platformCard)
                platform = null
            }
            section != Section.HOME -> showSection(Section.HOME)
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

    val hasGoogle = remember { AccountManager.get(context).authenticatorTypes.any { it.type == "com.google" } }

    /** AYN's own page on its stock firmware, LineageOS's page for the Odin, or Android's display page. */
    fun openVendorSettings() = try {
        val page = if (power.isVendor) {
            Intent().setClassName("com.odin.settings", "com.ro.settings.activity.MainSettingsActivity")
        } else {
            Intent().setClassName("org.lineageos.settings.ayn", "org.lineageos.settings.ayn.AynSettingsActivity")
        }
        context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
    LaunchedEffect(
        welcome, section, libraryTab, platform, settingsTab, detail?.id, group, query != null, library.loaded, library.games.isEmpty(), homePresses, wakes,
    ) {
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
    LaunchedEffect(inputMode, hasFocus) { if (!hasFocus) focusPage() }

    // Live numbers, only while someone is looking at them.
    // "Esfriando" in the top bar is followed too, until it goes away.
    val cooling = power.state?.limited == true
    LaunchedEffect(section, detail != null, panel, cooling) {
        if (panel) return@LaunchedEffect
        if (section != Section.POWER && detail == null && !cooling) return@LaunchedEffect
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

    // One colour for the sticks and for the launcher's details.
    val sticks = lights?.state?.takeIf { it.lit }
    var gameColor by remember { mutableStateOf<Int?>(null) }
    val shared = when (lights?.mode.takeIf { sticks != null }) {
        LightMode.GAME -> lit?.let { ledOf(tintFor(it, rememberArtwork(it)).main) } ?: gameColor
        LightMode.POWER -> power.state?.active?.mode?.let { ledOf(colorOf(it)) }
        LightMode.DEVICE -> sticks?.rgb
        null -> null
    }
    LaunchedEffect(shared, lights?.mode) {
        if (shared == null || lights == null || lights.mode == LightMode.DEVICE) return@LaunchedEffect
        delay(STICKS_DELAY_MS) // the cover may still be loading, and each write reaches the disk
        if (lights.mode == LightMode.GAME) gameColor = shared
        lights.paint(shared)
    }
    val accent by animateColorAsState(shared?.let(::accentOf) ?: ValhallaColors.Accent, tween(400), label = "accent")

    fun emulatorOf(item: LibraryItem): String? = RomSystems.byId(item.system)?.let { system ->
        val installed = launcher.installedEmulators(system)
        (installed.firstOrNull { it.label == library.preferredEmulator(system.id) } ?: installed.firstOrNull())?.label
    }

    fun askEmulator(system: RomSystem) {
        val installed = launcher.installedEmulators(system)
        if (installed.isEmpty()) {
            message = "Falta um emulador de ${system.label}. Instale: ${system.emulators.joinToString(" ou ") { it.label }}."
            return
        }
        val chosen = installed.firstOrNull { it.label == library.preferredEmulator(system.id) } ?: installed.first()
        ask(
            Question(
                "Emulador de ${system.label}", "Vale para todos os jogos deste console.",
                installed.map { Choice(it.label, if (it == chosen) "✓ Em uso" else "") { library.preferEmulator(system.id, it.label) } },
                installed.indexOf(chosen),
            ),
        )
    }

    fun savePower(item: LibraryItem, choice: PowerChoice?) {
        library.setPower(item, choice)
        val what = choice?.let { "Salvo: ${it.label} em ${item.title}." }
            ?: automatic(item)?.let { "${item.title} abre em ${it.mode.label}." }
            ?: "${item.title} segue o modo do console."
        message = if (power.isSimulated) "$what Só tem efeito na ROM Valhalla." else what
    }

    fun askPower(item: LibraryItem) {
        val saved = library.power(item)
        val advised = KnownPresets.byPackage[item.packageName]
        val auto = automatic(item)
        val base = saved ?: auto ?: advised?.let { PowerChoice(it.profile, it.profile.refreshOrDefault(it.refreshHz)) }
            ?: power.state?.global ?: PowerChoice(PowerProfile.BALANCED, PowerProfile.BALANCED.defaultRefreshHz)
        fun choose(mode: PowerProfile) = savePower(item, base.to(mode, rates))
        ask(
            Question(
                "Modo de energia", "Vale sempre que ${item.title} abrir. Ao sair, volta o modo do console.",
                listOf(
                    Choice(
                        if (auto == null) "Seguir o console" else "Automático", if (saved == null) "✓ Ativo" else "",
                        auto?.let { "Jogo pesado: ${it.mode.label} e memória limpa ao abrir" } ?: power.state?.global?.mode?.label,
                    ) { savePower(item, null) },
                ) +
                    PowerProfile.entries.map { mode ->
                        val mark = "✓ Ativo".takeIf { mode == saved?.mode } ?: "Sugerido".takeIf { mode == (auto?.mode ?: advised?.profile) }
                        Choice(mode.label, listOfNotNull(power.ceiling(mode), mark).joinToString("  ·  "), power.describe(mode), colorOf(mode)) { choose(mode) }
                    },
                if (saved == null) 0 else saved.mode.ordinal + 1,
            ),
        )
    }

    CompositionLocalProvider(LocalAccent provides accent) { Surface(modifier = Modifier.fillMaxSize(), color = ValhallaColors.Background) {
        Backdrop(lit, hero = detail != null)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset { care.shift }
                .safeDrawingPadding()
                .onFocusChanged { hasFocus = it.hasFocus },
        ) {
            val running = power.state?.takeUnless { power.isSimulated }
            TopBar(running?.modeLabel, running?.limited == true, { gamepad.onSearch() }.takeIf { !welcome })
            val page = if (welcome) "welcome" else detail?.let { it.id + group?.name.orEmpty() } ?: if (query != null) "search" else section.name
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.fillMaxSize().pageEntrance(page)) {
                    val search = query
                    when {
                        welcome -> WelcomeScreen(
                            welcomeWifi, { welcomeWifi = true }, library.folders.size, pageFocus,
                            onGoogle = {
                                openSettings(Intent(Settings.ACTION_ADD_ACCOUNT).putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google")))
                            }.takeIf { hasGoogle },
                            onAddFolder = { pick(pickRoms, null) },
                            onDone = firstRun::finish,
                            ask = ::ask,
                        )
                        detail != null -> DetailScreen(
                            item = detail,
                            group = group,
                            cameFrom = cameFrom,
                            onGroup = {
                                cameFrom = it
                                group = it
                            },
                            favorite = detail.id in library.favorites,
                            pageFocus = pageFocus,
                            saved = library.power(detail),
                            automatic = automatic(detail),
                            power = power,
                            emulator = emulatorOf(detail),
                            isOpen = library.openGame?.id == detail.id,
                            onPlay = { play(detail, returnTo ?: detail.id) },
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
                            stored = library.isStored(detail),
                            onStored = { library.setStored(detail, it) },
                            onPower = { askPower(detail) },
                            onRefresh = { library.power(detail)?.let { ask(askRefresh(it, rates) { choice -> savePower(detail, choice) }) } },
                            onEmulator = { RomSystems.byId(detail.system)?.let(::askEmulator) },
                            tuning = tools.tuning(detail.id),
                            readyCpu = HeavyGames.cpuFor(detail),
                            batteryUse = remember(detail.id, library.openGame) { BatteryUse.of(context).summary(detail.id) },
                            onTuning = { tools.setTuning(detail.id, it) },
                            onEditTouches = { play(detail, returnTo ?: detail.id, editTouches = true) },
                        )
                        search != null -> SearchScreen(library, pageFocus, returnTo, search, { query = it }, actions)
                        section == Section.HOME -> key(homePresses) {
                            HomeScreen(
                                library, homeTab, { homeTab = it }, pageFocus, returnTo, actions, ::emulatorOf,
                                onPlatform = { showLibrary(LibraryTab.PLATFORMS, it) },
                                onSetup = { settingsTab = SettingsTab.GAMES; showSection(Section.SETTINGS) },
                            )
                        }
                        section == Section.LIBRARY -> LibraryScreen(
                            library, libraryTab, { showLibrary(it) }, platform, { showLibrary(LibraryTab.PLATFORMS, it) },
                            gamesGrid, pageFocus, returnTo, actions, letters,
                            onSetup = { settingsTab = SettingsTab.GAMES; showSection(Section.SETTINGS) },
                        )
                        section == Section.APPS -> AppsHome(library, appsGrid, pageFocus, returnTo, actions, letters)
                        section == Section.POWER -> PowerScreen(
                            power, pageFocus,
                            onChoice = { choice -> scope.launch { message = power.setGlobal(choice) } },
                            onFanCurve = { curve -> scope.launch { message = power.setFanCurve(curve) } },
                            onVendorSettings = ::openVendorSettings,
                            ask = ::ask,
                        )
                        else -> SettingsScreen(
                            library, launcher, tools, lights, { change -> scope.launch { lights?.change() } }, settingsTab, { settingsTab = it }, pageFocus,
                            onAddFolder = { pick(pickRoms, null) },
                            onArtFolder = { pick(pickArt, null) },
                            onRescan = ::rescan,
                            onFindCovers = { scope.launch { message = library.findCovers(again = true) ?: message } },
                            onSystem = { openSettings(Intent(it)) },
                            onVendorSettings = ::openVendorSettings,
                            onOverlayPermission = {
                                openSettings(
                                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)),
                                )
                            },
                            onEmulator = ::askEmulator,
                            ask = ::ask,
                        )
                    }
                }
                message?.let { text ->
                    Text(
                        text = text,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = PAGE_MARGIN, vertical = 10.dp)
                            .background(Color(0xFF14293D), RoundedCornerShape(CORNER))
                            .border(1.dp, accent, RoundedCornerShape(CORNER))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            val card = focused?.first
            Footer(
                confirm = when {
                    detail != null || card == null -> "Selecionar"
                    card.isGame -> if (library.openGame?.id == card.id) "Voltar ao jogo" else "Jogar"
                    else -> "Abrir"
                },
                options = if (detail != null) null else if (card != null) "Opções" else if (query.isNullOrEmpty()) null else "Apagar",
                onMenu = ::openMenu,
                onPanel = { setPanel(true) },
                setup = welcome,
                letters = letters.ready,
                subjects = section == Section.SETTINGS && detail == null && query == null,
                search = query == null,
                back = if (welcome) welcomeWifi else section != Section.HOME || detail != null || query != null,
            )
        }
        SideMenu(menu, cursor, { goTo(MenuEntry.entries[it]) }) { menu = false }
        QuestionBox(question, cursor, ::answer) { question = null }
        PerformanceDrawer(panel, power, ::setPanel, picked, pickProblem, ::nextMode)
        Dusk(care)
    } }
}

private const val MESSAGE_MS = 6_000L
private const val STATUS_MS = 2_000L
private const val PICK_DELAY_MS = 700L
private const val LIGHT_DELAY_MS = 150L
private const val STICKS_DELAY_MS = 400L

/** A new page slides in a few pixels. */
@Composable
private fun Modifier.pageEntrance(page: String): Modifier {
    val shown = remember(page) { Animatable(0f) }
    LaunchedEffect(shown) { shown.animateTo(1f, tween(200)) }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1f - shown.value) * 12.dp.toPx()
    }
}
