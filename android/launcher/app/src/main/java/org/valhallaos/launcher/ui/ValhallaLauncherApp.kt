package org.valhallaos.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.valhallaos.launcher.data.InstalledAppsRepository
import org.valhallaos.launcher.data.SampleLibrary
import org.valhallaos.launcher.model.AppEntry
import org.valhallaos.launcher.model.GameEntry
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.SupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.supervisor.UltraGate
import org.valhallaos.launcher.ui.theme.ValhallaColors

enum class Section(val label: String) { GAMES("Jogos"), APPS("Aplicativos") }

/** Unified detail target for a game or an app. */
private data class DetailTarget(
    val title: String,
    val packageName: String?,
    val profile: PowerProfile,
    val refreshHz: Int,
    val subtitle: String,
    val notes: String?,
)

/**
 * SteamOS-like shell: top status bar, left icon rail, Jogos home (hero +
 * library row), Aplicativos categories, and a per-item detail screen with
 * mode controls that only *request* changes from the supervisor.
 */
@Composable
fun ValhallaLauncherApp(supervisor: SupervisorClient, gamepad: GamepadRouter = remember { GamepadRouter() }) {
    val context = LocalContext.current
    val installedApps = remember { InstalledAppsRepository(context) }
    val scope = rememberCoroutineScope()
    // Attached to one item of whichever page is showing: the item to start on.
    val pageFocus = remember { FocusRequester() }
    val libraryScroll = rememberLazyListState()

    var section by remember { mutableStateOf(Section.GAMES) }
    var detail by remember { mutableStateOf<DetailTarget?>(null) }
    var supervisorState by remember { mutableStateOf<SupervisorState?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var lastOpened by remember { mutableStateOf<String?>(null) } // focus returns here on B

    LaunchedEffect(Unit) {
        when (val result = supervisor.request(SupervisorRequest.QueryState)) {
            is SupervisorResult.Accepted -> supervisorState = result.state
            is SupervisorResult.Denied -> message = result.reason
        }
    }

    fun showSection(target: Section) {
        section = target
        detail = null
        lastOpened = null
    }

    SideEffect {
        gamepad.onPreviousSection = { showSection(Section.GAMES) }
        gamepad.onNextSection = { showSection(Section.APPS) }
    }
    // Always enabled: on a home screen, B at the root must not close it.
    BackHandler {
        if (detail != null) detail = null else showSection(Section.GAMES)
    }

    // Lazy rows create their cards during layout, a frame or more later;
    // requestFocus() throws until the card exists.
    suspend fun focusPage() {
        for (attempt in 1..10) {
            withFrameNanos { }
            if (runCatching { pageFocus.requestFocus() }.isSuccess) break
        }
    }

    // Each page change removes the focused card: without this the controller
    // would have nothing selected.
    LaunchedEffect(section, detail) { focusPage() }

    // From touch back to the controller. Never steal a focus the D-pad press
    // itself has just placed.
    var hasFocus by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current.inputMode
    LaunchedEffect(inputMode) { if (!hasFocus) focusPage() }

    fun applyResult(result: SupervisorResult) {
        when (result) {
            is SupervisorResult.Accepted -> {
                supervisorState = result.state
                message = if (supervisor.isSimulated) {
                    "Aceito pelo supervisor (stub — nada foi aplicado no aparelho)."
                } else {
                    "Aceito pelo supervisor."
                }
            }
            is SupervisorResult.Denied -> message = "Negado: ${result.reason}"
        }
    }

    fun launch(target: DetailTarget) {
        val intent = installedApps.launchIntent(target.packageName)
        if (intent != null) {
            context.startActivity(intent)
        } else {
            message = "\"${target.title}\" não está instalado/launchable neste aparelho."
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = ValhallaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { hasFocus = it.hasFocus },
        ) {
            TopBar(section = section, state = supervisorState, simulated = supervisor.isSimulated)
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Rail(
                    section = section,
                    onSelect = ::showSection,
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val currentDetail = detail
                    when {
                        currentDetail != null -> DetailScreen(
                            target = currentDetail,
                            pageFocus = pageFocus,
                            installed = installedApps.isInstalled(currentDetail.packageName),
                            state = supervisorState,
                            simulated = supervisor.isSimulated,
                            onLaunch = { launch(currentDetail) },
                            onApplyMode = { mode, ultraOptIn ->
                                scope.launch {
                                    applyResult(
                                        supervisor.request(
                                            SupervisorRequest.ApplyProfile(
                                                packageName = currentDetail.packageName ?: currentDetail.title,
                                                profile = mode,
                                                refreshHz = mode.refreshOrDefault(currentDetail.refreshHz),
                                                ultraOptIn = ultraOptIn,
                                            ),
                                        ),
                                    )
                                }
                            },
                            onBack = { detail = null },
                        )
                        section == Section.GAMES -> GamesHome(
                            games = SampleLibrary.games,
                            pageFocus = pageFocus,
                            lastOpened = lastOpened,
                            scroll = libraryScroll,
                            onOpen = { game, card ->
                                lastOpened = card
                                detail = game.toDetailTarget()
                            },
                        )
                        else -> AppsHome(
                            pageFocus = pageFocus,
                            lastOpened = lastOpened,
                            onOpen = { app ->
                                lastOpened = app.id
                                detail = app.toDetailTarget()
                            },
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
            FooterHints()
        }
    }
}

@Composable
private fun TopBar(section: Section, state: SupervisorState?, simulated: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ValhallaColors.Surface)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Valhalla OS", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Spacer(Modifier.width(24.dp))
        Text(section.label, color = ValhallaColors.Accent, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        val mock = if (simulated) " (MOCK)" else ""
        val status = if (state == null) {
            "supervisor: consultando…"
        } else {
            "${state.activeProfile.label} · ${state.refreshHz} Hz · " +
                "bateria ${state.batteryPercent ?: "?"}% · " +
                "${state.temperatureC?.toInt() ?: "?"} °C$mock"
        }
        Text(status, color = ValhallaColors.Muted)
    }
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
private fun GamesHome(
    games: List<GameEntry>,
    pageFocus: FocusRequester,
    lastOpened: String?,
    scroll: LazyListState,
    onOpen: (GameEntry, card: String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val hero = games.firstOrNull()
        val startOnHero = games.none { it.id == lastOpened }
        if (hero != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ValhallaColors.SurfaceVariant, RoundedCornerShape(16.dp))
                    .gamepadCard(
                        onConfirm = { onOpen(hero, HERO_CARD) },
                        focusRequester = pageFocus.takeIf { startOnHero },
                    )
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        hero.lastPlayedLabel ?: "Continuar jogando",
                        color = ValhallaColors.Accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(hero.title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
                    Text(
                        "${hero.profile.label} · ${hero.refreshHz} Hz · " +
                            "Turnip ${hero.turnipLabel ?: "sistema"} · ${hero.presetStatus.label}",
                        color = ValhallaColors.Muted,
                    )
                    Text("▶  Abrir", color = ValhallaColors.PlayGreen, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Biblioteca", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(games, key = { it.id }) { game ->
                Box(
                    modifier = Modifier
                        .width(200.dp)
                        .height(128.dp)
                        .background(ValhallaColors.Surface, RoundedCornerShape(12.dp))
                        .gamepadCard(
                            onConfirm = { onOpen(game, game.id) },
                            focusRequester = pageFocus.takeIf { game.id == lastOpened },
                        )
                        .padding(12.dp),
                ) {
                    Column {
                        Text(
                            game.title,
                            fontWeight = FontWeight.Bold,
                            color = ValhallaColors.OnSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${game.profile.label} · ${game.refreshHz} Hz",
                            color = ValhallaColors.Muted,
                            fontSize = 13.sp,
                        )
                        Text(game.presetStatus.label, color = ValhallaColors.Accent, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsHome(
    pageFocus: FocusRequester,
    lastOpened: String?,
    onOpen: (AppEntry) -> Unit,
) {
    val startOn = lastOpened ?: SampleLibrary.appCategories.firstOrNull()?.apps?.firstOrNull()?.id
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            "Aplicativos Android completos, sem virar grade genérica de celular. " +
                "Play Store só na edição Full (Google real); Lite é o padrão.",
            color = ValhallaColors.Muted,
        )
        SampleLibrary.appCategories.forEach { category ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(category.label, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
                Text(category.description, color = ValhallaColors.Muted, fontSize = 13.sp)
                category.apps.chunked(APP_COLUMNS).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        row.forEach { app ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(ValhallaColors.Surface, RoundedCornerShape(12.dp))
                                    .gamepadCard(
                                        onConfirm = { onOpen(app) },
                                        focusRequester = pageFocus.takeIf { app.id == startOn },
                                    )
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(app.label, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
                                Text(
                                    "${app.profile.label} · ${app.refreshHz} Hz",
                                    color = ValhallaColors.Muted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                        repeat(APP_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailScreen(
    target: DetailTarget,
    pageFocus: FocusRequester,
    installed: Boolean,
    state: SupervisorState?,
    simulated: Boolean,
    onLaunch: () -> Unit,
    onApplyMode: (PowerProfile, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var selectedMode by remember(target.title) { mutableStateOf(target.profile) }
    var optIn by remember(target.title) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(target.title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        Text(target.subtitle, color = ValhallaColors.Muted)
        Text(
            "Pacote: ${target.packageName ?: "a confirmar"} · " +
                if (installed) "instalado" else "não instalado neste aparelho",
            color = ValhallaColors.Muted,
        )
        target.notes?.let { Text(it, color = ValhallaColors.OnSurface) }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PadButton(
                text = "▶  Jogar / Abrir",
                onClick = onLaunch,
                modifier = Modifier.focusRequester(pageFocus),
                color = ValhallaColors.PlayGreen,
            )
            PadButton(text = "Voltar (B)", onClick = onBack)
        }

        Text(
            "Modo de energia",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = ValhallaColors.OnSurface,
        )
        state?.let {
            Text(
                "Ativo agora${if (simulated) " (MOCK, nada é aplicado no aparelho)" else ""}: " +
                    "${it.activeProfile.label} · ${it.refreshHz} Hz",
                color = ValhallaColors.Accent,
            )
        }
        Row(
            modifier = Modifier.height(IntrinsicSize.Min), // all four cards equally tall
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PowerProfile.entries.forEach { mode ->
                val selected = mode == selectedMode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(
                            if (selected) ValhallaColors.SurfaceVariant else ValhallaColors.Surface,
                            RoundedCornerShape(12.dp),
                        )
                        .gamepadCard(onConfirm = { selectedMode = mode })
                        .padding(12.dp),
                ) {
                    Column {
                        Text(
                            if (selected) "✓ ${mode.label}" else mode.label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = ValhallaColors.OnSurface,
                        )
                        Text(mode.description, color = ValhallaColors.Muted, fontSize = 12.sp)
                        Text(
                            "CPU ${mode.cpuPrimeMaxKhz / 1000} MHz\nGPU ${mode.gpuMaxMhz} MHz",
                            color = ValhallaColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
        if (selectedMode == PowerProfile.ULTRA) {
            Text(
                "Exige bateria ≥ ${UltraGate.MIN_BATTERY_PERCENT}% e no máximo " +
                    "${UltraGate.MAX_START_TEMP_C.toInt()} °C para iniciar. Se esquentar, volta para Performance.",
                color = ValhallaColors.Muted,
            )
            Row(
                modifier = Modifier.gamepadCard(onConfirm = { optIn = !optIn }).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(checked = optIn, onCheckedChange = null)
                Text(
                    "Confirmo a GPU em overclock para este jogo nesta sessão",
                    color = ValhallaColors.OnSurface,
                )
            }
        }
        PadButton(
            text = "Aplicar ${selectedMode.label} · ${selectedMode.refreshOrDefault(target.refreshHz)} Hz",
            onClick = { onApplyMode(selectedMode, optIn) },
        )
        Text(
            "Ao sair do jogo, o supervisor restaura o perfil global (Balanceado).",
            color = ValhallaColors.Muted,
            fontSize = 13.sp,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Material button with the same focus ring as the cards. */
@Composable
private fun PadButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = ValhallaColors.SurfaceVariant,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.focusRing(interactionSource, CircleShape),
        colors = ButtonDefaults.buttonColors(containerColor = color),
        interactionSource = interactionSource,
    ) { Text(text) }
}

private const val HERO_CARD = "hero"
private const val APP_COLUMNS = 3

@Composable
private fun FooterHints() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ValhallaColors.Surface)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text("A  Confirmar", color = ValhallaColors.Muted)
        Text("B  Voltar", color = ValhallaColors.Muted)
        Text("LB/RB  Jogos / Aplicativos", color = ValhallaColors.Muted)
        Text("Direcional / analógico  Navegar", color = ValhallaColors.Muted)
    }
}

private fun GameEntry.toDetailTarget() = DetailTarget(
    title = title,
    packageName = packageName,
    profile = profile,
    refreshHz = refreshHz,
    subtitle = "${kind.name} · ${profile.label} · $refreshHz Hz · " +
        "Turnip ${turnipLabel ?: "sistema"} · ${presetStatus.label}",
    notes = notes,
)

private fun AppEntry.toDetailTarget() = DetailTarget(
    title = label,
    packageName = packageName,
    profile = profile,
    refreshHz = refreshHz,
    subtitle = "${profile.label} · $refreshHz Hz",
    notes = notes,
)
