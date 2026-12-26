package org.valhallaos.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.valhallaos.launcher.data.InstalledAppsRepository
import org.valhallaos.launcher.data.SampleLibrary
import org.valhallaos.launcher.model.AppEntry
import org.valhallaos.launcher.model.GameEntry
import org.valhallaos.launcher.model.OcStage
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.SupervisorClient
import org.valhallaos.launcher.supervisor.SupervisorRequest
import org.valhallaos.launcher.supervisor.SupervisorResult
import org.valhallaos.launcher.supervisor.SupervisorState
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
 * profile/OC controls that only *request* changes from the supervisor.
 */
@Composable
fun ValhallaLauncherApp(supervisor: SupervisorClient) {
    val context = LocalContext.current
    val installedApps = remember { InstalledAppsRepository(context) }
    val scope = rememberCoroutineScope()
    val initialFocus = remember { FocusRequester() }

    var section by remember { mutableStateOf(Section.GAMES) }
    var detail by remember { mutableStateOf<DetailTarget?>(null) }
    var supervisorState by remember { mutableStateOf<SupervisorState?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        when (val result = supervisor.request(SupervisorRequest.QueryState)) {
            is SupervisorResult.Accepted -> supervisorState = result.state
            is SupervisorResult.Denied -> message = result.reason
        }
        runCatching { initialFocus.requestFocus() }
    }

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
                .gamepadSections(
                    onPreviousSection = { section = Section.GAMES; detail = null },
                    onNextSection = { section = Section.APPS; detail = null },
                    onBack = {
                        when {
                            detail != null -> { detail = null; true }
                            section == Section.APPS -> { section = Section.GAMES; true }
                            else -> false // home root: let the system decide
                        }
                    },
                ),
        ) {
            TopBar(section = section, state = supervisorState, simulated = supervisor.isSimulated)
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Rail(
                    section = section,
                    onSelect = { section = it; detail = null },
                )
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val currentDetail = detail
                    when {
                        currentDetail != null -> DetailScreen(
                            target = currentDetail,
                            installed = installedApps.isInstalled(currentDetail.packageName),
                            state = supervisorState,
                            simulated = supervisor.isSimulated,
                            onLaunch = { launch(currentDetail) },
                            onApplyProfile = {
                                scope.launch {
                                    applyResult(
                                        supervisor.request(
                                            SupervisorRequest.ApplyProfile(
                                                packageName = currentDetail.packageName ?: currentDetail.title,
                                                profile = currentDetail.profile,
                                                refreshHz = currentDetail.refreshHz,
                                            ),
                                        ),
                                    )
                                }
                            },
                            onRequestOc = { stage, optIn ->
                                scope.launch {
                                    applyResult(
                                        supervisor.request(
                                            SupervisorRequest.RequestOcStage(
                                                packageName = currentDetail.packageName ?: currentDetail.title,
                                                stage = stage,
                                                explicitOptIn = optIn,
                                            ),
                                        ),
                                    )
                                }
                            },
                            onBack = { detail = null },
                        )
                        section == Section.GAMES -> GamesHome(
                            games = SampleLibrary.games,
                            initialFocus = initialFocus,
                            onOpen = { game -> detail = game.toDetailTarget() },
                        )
                        else -> AppsHome(
                            onOpen = { app -> detail = app.toDetailTarget() },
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
            .width(180.dp)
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
        Spacer(Modifier.weight(1f))
        Text("LB / RB troca de seção", color = ValhallaColors.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun GamesHome(
    games: List<GameEntry>,
    initialFocus: FocusRequester,
    onOpen: (GameEntry) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        val hero = games.firstOrNull()
        if (hero != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(ValhallaColors.SurfaceVariant, RoundedCornerShape(16.dp))
                    .gamepadCard(onConfirm = { onOpen(hero) }, focusRequester = initialFocus)
                    .padding(24.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        hero.lastPlayedLabel ?: "Continuar jogando",
                        color = ValhallaColors.Accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(hero.title, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
                    Text(
                        "${hero.profile.label} · ${hero.refreshHz} Hz · " +
                            "Turnip ${hero.turnipLabel ?: "sistema"} · ${hero.presetStatus.label}",
                        color = ValhallaColors.Muted,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("▶  Jogar", color = ValhallaColors.PlayGreen, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Biblioteca", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            items(games, key = { it.id }) { game ->
                Box(
                    modifier = Modifier
                        .width(220.dp)
                        .height(300.dp)
                        .background(ValhallaColors.Surface, RoundedCornerShape(12.dp))
                        .gamepadCard(onConfirm = { onOpen(game) })
                        .padding(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(game.title, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
                        Text(game.kind.name, color = ValhallaColors.Muted, fontSize = 12.sp)
                        Text(
                            "${game.profile.label} · ${game.refreshHz} Hz",
                            color = ValhallaColors.Muted,
                        )
                        Text(game.presetStatus.label, color = ValhallaColors.Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsHome(onOpen: (AppEntry) -> Unit) {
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
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 220.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.height(((category.apps.size + 2) / 3 * 120).dp),
                ) {
                    items(category.apps, key = { it.id }) { app ->
                        Box(
                            modifier = Modifier
                                .height(104.dp)
                                .background(ValhallaColors.Surface, RoundedCornerShape(12.dp))
                                .gamepadCard(onConfirm = { onOpen(app) })
                                .padding(16.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(app.label, fontWeight = FontWeight.Bold, color = ValhallaColors.OnSurface)
                                Text(
                                    "${app.profile.label} · ${app.refreshHz} Hz",
                                    color = ValhallaColors.Muted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailScreen(
    target: DetailTarget,
    installed: Boolean,
    state: SupervisorState?,
    simulated: Boolean,
    onLaunch: () -> Unit,
    onApplyProfile: () -> Unit,
    onRequestOc: (OcStage, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var selectedStage by remember(target.title) { mutableStateOf(OcStage.OC0_STOCK) }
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
            Button(
                onClick = onLaunch,
                colors = ButtonDefaults.buttonColors(containerColor = ValhallaColors.PlayGreen),
            ) { Text("▶  Jogar / Abrir") }
            Button(onClick = onApplyProfile) {
                Text("Aplicar perfil ${target.profile.label} · ${target.refreshHz} Hz")
            }
            Button(onClick = onBack) { Text("Voltar (B)") }
        }

        Text(
            "Perfil de overclock (solicitação ao supervisor)",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = ValhallaColors.OnSurface,
        )
        Text(
            "CPU prime + GPU apenas, sem overvolt. Gates: carregando, bateria ≥ 40%, " +
                "temperatura ≤ 70 °C e confirmação explícita por jogo. " +
                if (simulated) "Supervisor em modo stub: nada é aplicado no aparelho." else "",
            color = ValhallaColors.Muted,
        )
        state?.let {
            Text(
                "Estado atual${if (simulated) " (MOCK)" else ""}: ${it.activeProfile.label}, " +
                    "${it.activeOcStage.label} (${it.activeOcStage.cpuPrimeMhz} / ${it.activeOcStage.gpuMhz} MHz), " +
                    "${it.refreshHz} Hz",
                color = ValhallaColors.Accent,
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(OcStage.entries, key = { it.id }) { stage ->
                val selected = stage == selectedStage
                Box(
                    modifier = Modifier
                        .background(
                            if (selected) ValhallaColors.SurfaceVariant else ValhallaColors.Surface,
                            RoundedCornerShape(12.dp),
                        )
                        .gamepadCard(onConfirm = { selectedStage = stage })
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Column {
                        Text(
                            stage.label,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = ValhallaColors.OnSurface,
                        )
                        Text(
                            "${stage.cpuPrimeMhz} / ${stage.gpuMhz} MHz",
                            color = ValhallaColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = optIn, onCheckedChange = { optIn = it })
            Text(
                "Confirmo o overclock para este jogo nesta sessão",
                color = ValhallaColors.OnSurface,
            )
        }
        Button(onClick = { onRequestOc(selectedStage, optIn) }) {
            Text("Solicitar ${selectedStage.label} ao supervisor")
        }
        Text(
            "Ao sair do jogo, o supervisor restaura o perfil global (Balanceado).",
            color = ValhallaColors.Muted,
            fontSize = 13.sp,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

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
        Text("D-pad  Navegar", color = ValhallaColors.Muted)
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
