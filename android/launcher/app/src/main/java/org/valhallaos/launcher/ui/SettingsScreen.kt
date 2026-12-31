package org.valhallaos.launcher.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import org.valhallaos.launcher.console.PadTest
import org.valhallaos.launcher.console.PowerMenu
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.RomSystem
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.game.GamePrefs
import org.valhallaos.launcher.game.describe
import org.valhallaos.launcher.game.tvOf
import org.valhallaos.launcher.lock.LockScreen
import org.valhallaos.launcher.lock.ValhallaApplication
import org.valhallaos.launcher.supervisor.LightMode
import org.valhallaos.launcher.supervisor.SUPERVISOR_FEATURE
import org.valhallaos.launcher.supervisor.ScreenLight
import org.valhallaos.launcher.supervisor.StickLights

/** In the order of the list: what changes from day to day comes first. All nine fit on the Odin's screen. */
enum class SettingsTab(val label: String, val glyph: Glyph) {
    WIFI("Wi-Fi", Glyph.WIFI), BLUETOOTH("Bluetooth", Glyph.BLUETOOTH), SOUND("Som", Glyph.SOUND), SCREEN("Tela", Glyph.SUN),
    LIGHTS("Luzes", Glyph.BULB), TV("TV", Glyph.TV), GAMES("Jogos", Glyph.FOLDER), EMULATORS("Emuladores", Glyph.PAD),
    SYSTEM("Sistema", Glyph.SLIDERS),
}

private val CONSOLE_TABS = setOf(SettingsTab.WIFI, SettingsTab.BLUETOOTH, SettingsTab.SOUND, SettingsTab.SCREEN)

/** True as part of Valhalla OS, where the launcher does what Android's settings do elsewhere. */
fun isConsole(context: Context) = Build.VERSION.SDK_INT >= 31 && context.packageManager.hasSystemFeature(SUPERVISOR_FEATURE)

/** Without lights to change, their page does not show; nor the console's own ones outside Valhalla OS. */
fun settingsTabs(lights: StickLights?, console: Boolean) =
    SettingsTab.entries.filter { (it != SettingsTab.LIGHTS || lights?.state != null) && (console || it !in CONSOLE_TABS) }

/** Subjects on the left (LB and RB change them), what each one has on the right. */
@Composable
fun SettingsScreen(
    library: Library,
    launcher: GameLauncher,
    tools: GamePrefs,
    lights: StickLights?,
    onLights: (suspend StickLights.() -> Unit) -> Unit,
    tab: SettingsTab,
    onTab: (SettingsTab) -> Unit,
    pageFocus: FocusRequester,
    onAddFolder: () -> Unit,
    onArtFolder: () -> Unit,
    onRescan: () -> Unit,
    onFindCovers: () -> Unit,
    onSystem: (action: String) -> Unit,
    onVendorSettings: () -> Unit,
    onOverlayPermission: () -> Unit,
    onEmulator: (RomSystem) -> Unit,
    ask: (Question) -> Unit,
) = Column(Modifier.fillMaxSize()) {
    val context = LocalContext.current
    val console = remember { isConsole(context) }
    PageTitle("Configurações", modifier = Modifier.padding(horizontal = PAGE_MARGIN).padding(bottom = 6.dp))
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(210.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = PAGE_MARGIN, end = 4.dp, top = 3.dp)) {
            settingsTabs(lights, console).forEach { entry -> Subject(entry, entry == tab) { onTab(entry) } }
        }
        key(tab) {
            Column(
                Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = PAGE_MARGIN, top = 3.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                when (tab) {
                    SettingsTab.GAMES -> {
                        Help("Adicione a pasta que tem uma subpasta por console: snes, ps2, switch… O launcher nunca apaga arquivos.")
                        OptionRow("Adicionar pasta", onAddFolder, focus = pageFocus, opens = true)
                        OptionRow("Atualizar biblioteca", onRescan, if (library.scanning) "Atualizando…" else "${library.games.size} jogos")
                        // One folder per console is common: in a row each, they would bury what comes after.
                        if (library.folders.isNotEmpty()) {
                            OptionRow("Pastas", { ask(folderList(library, ask)) }, "${library.folders.size}", opens = true)
                        }
                        OptionRow(
                            "Capas automáticas", library::toggleAutoCovers, if (library.autoCovers) "Ligadas" else "Desligadas",
                            "Busca pelo nome do jogo no libretro-thumbnails (GitHub) e no GameTDB.com.",
                        )
                        OptionRow("Buscar capas agora", onFindCovers, if (library.findingCovers) "Buscando…" else "")
                        OptionRow(
                            "Pasta de capas", onArtFolder, library.artFolder?.let(::folderName) ?: "Escolher",
                            "As suas têm prioridade. Também valem covers ou images em cada console, ou downloaded_media do ES-DE.", opens = true,
                        )
                        InGame(tools, onOverlayPermission)
                    }
                    SettingsTab.EMULATORS -> {
                        val systems = library.games.mapNotNull { RomSystems.byId(it.system) }.distinct()
                        Help(if (systems.isEmpty()) "Adicione jogos de console para escolher os emuladores." else "Qual emulador abre os jogos de cada console.")
                        if (systems.isEmpty()) OptionRow("Adicionar jogos", { onTab(SettingsTab.GAMES) }, focus = pageFocus, opens = true)
                        systems.forEachIndexed { index, system ->
                            val installed = remember(system, library.apps) { launcher.installedEmulators(system) }
                            val chosen = installed.firstOrNull { it.label == library.preferredEmulator(system.id) } ?: installed.firstOrNull()
                            OptionRow(
                                system.label, { onEmulator(system) }, chosen?.label ?: "Falta instalar",
                                focus = pageFocus.takeIf { index == 0 }, opens = true,
                            )
                        }
                    }
                    SettingsTab.LIGHTS -> {
                        val level = lights?.state?.level
                        Help(
                            "Os analógicos e os detalhes do launcher usam a mesma cor." +
                                if (level == null) " O brilho se ajusta no menu da AYN." else "",
                        )
                        val lit = lights?.state?.lit == true
                        OptionRow("Luz dos analógicos", { onLights { toggle() } }, if (lit) "Ligada" else "Desligada", focus = pageFocus)
                        LightMode.entries.forEach { mode ->
                            OptionRow(mode.label, { onLights { choose(mode) } }, if (lit && mode == lights?.mode) "✓ Em uso" else "", mode.detail)
                        }
                        if (level != null) OptionRow("Brilho da luz", { onLights { brighten() } }, "$level%")
                        OptionRow(if (level == null) "Brilho e cor no menu da AYN" else "Mais ajustes dos controles e da luz", onVendorSettings, opens = true)
                    }
                    SettingsTab.TV -> {
                        Help(rememberTv()?.let { "Ligada: $it" } ?: "Nenhuma TV conectada. Ligue pelo USB-C ou transmita sem fio.")
                        OptionRow(
                            "Jogos na TV", tools::toggleDirectToTv, if (tools.directToTv) "Direto" else "Espelhar",
                            "Direto usa a resolução da TV. Se o jogo não aceitar, use espelhar.", focus = pageFocus,
                        )
                        OptionRow(
                            "Tela do Odin durante o jogo", tools::togglePanelOffOnTv, if (tools.panelOffOnTv) "Apagada" else "Ligada",
                            "Apagar a tela só funciona na ROM Valhalla, com a TV no cabo.",
                        )
                        OptionRow("Transmitir sem fio", { onSystem(Settings.ACTION_CAST_SETTINGS) }, opens = true)
                    }
                    SettingsTab.WIFI -> if (Build.VERSION.SDK_INT >= 31) WifiPage(pageFocus, ask)
                    SettingsTab.BLUETOOTH -> BluetoothPage(pageFocus, ask)
                    SettingsTab.SOUND -> SoundPage(pageFocus)
                    SettingsTab.SCREEN -> ScreenPage(pageFocus, onOverlayPermission)
                    SettingsTab.SYSTEM -> if (console) {
                        OptionRow("Desligar ou reiniciar", { context.startActivity(Intent(context, PowerMenu::class.java)) }, focus = pageFocus, opens = true)
                        PadTestRow()
                        ZoneRow(ask)
                        OptionRow("Versão", {}, remember { systemVersion(context) }, "Para atualizar, use o pacote do Valhalla no PC. Jogos e saves ficam.")
                        Help("Idioma e armazenamento ainda ficam nos ajustes do Android.")
                        OptionRow("Ajustes avançados", { onSystem(Settings.ACTION_SETTINGS) }, opens = true)
                        OptionRow("Ajustes do Odin", onVendorSettings, opens = true)
                    } else {
                        val dims = brightnessRow(pageFocus)
                        ScreenCareRow()
                        LockRow(onOverlayPermission)
                        BackdropRow()
                        PadTestRow()
                        Help("Páginas do próprio Android e da AYN.")
                        SYSTEM_PAGES.forEachIndexed { index, (label, action) ->
                            OptionRow(label, { onSystem(action) }, focus = pageFocus.takeIf { index == 0 && !dims }, opens = true)
                        }
                        OptionRow("Ajustes do Odin", onVendorSettings, opens = true)
                    }
                }
            }
        }
    }
}

/** False when this console has no way to do it, and then nothing shows. */
@Composable
internal fun brightnessRow(pageFocus: FocusRequester?): Boolean {
    val context = LocalContext.current
    val screen = (context.applicationContext as? ValhallaApplication)?.screen?.takeIf { it.available } ?: return false
    val scope = rememberCoroutineScope()
    val (battery, charger) = screen.levels
    OptionRow(
        "Menos brilho na bateria", { scope.launch { screen.toggle(ScreenLight.plugged(context)) } }, onOff(screen.on),
        if (screen.on) "Bateria: $battery%. Carregador: $charger%. Mude o brilho e ele lembra de cada um."
        else "Baixa a tela para $battery% ao tirar do carregador e volta ao ligar.",
        focus = pageFocus,
    )
    return true
}

/** The lock page of Valhalla in place of Android's. */
@Composable
internal fun LockRow(onOverlayPermission: () -> Unit) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(LockScreen.enabled(context)) }
    if (canDrawOverGames()) {
        OptionRow(
            "Tela de bloqueio do Valhalla", { on = LockScreen.toggle(context) }, if (on) "Ligada" else "Desligada",
            "Aparece antes; a senha continua sendo a do Android.",
        )
    } else {
        OptionRow("Tela de bloqueio do Valhalla", onOverlayPermission, "Permitir", "Precisa de permissão para aparecer sobre outras telas.", opens = true)
    }
}

@Composable
private fun PadTestRow() {
    val context = LocalContext.current
    OptionRow("Testar controle", { PadTest.open(context) }, "Botões, analógicos e gatilhos", opens = true)
}

@Composable
private fun BackdropRow() {
    val context = LocalContext.current
    val backdrop = remember { Backdrop(context.applicationContext) }
    if (!backdrop.available) return
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(backdrop.on) }
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    OptionRow(
        "Fundo do Valhalla no Android",
        {
            if (!busy) {
                busy = true
                scope.launch {
                    refused = !backdrop.toggle()
                    on = backdrop.on
                    busy = false
                }
            }
        },
        onOff(on),
        if (refused) "O Android não deixou trocar o fundo." else "As montanhas atrás dos aplicativos abertos. Desligar volta ao fundo original do Android.",
    )
}

private fun systemVersion(context: Context) =
    "Valhalla ${context.packageManager.getPackageInfo(context.packageName, 0).versionName} · Android ${Build.VERSION.RELEASE}"

internal fun onOff(on: Boolean) = if (on) "Ligado" else "Desligado"

@Composable
private fun Help(text: String) = Note(text, Modifier.padding(bottom = 8.dp))

@Composable
private fun Subject(entry: SettingsTab, on: Boolean, open: () -> Unit) {
    // Large letters can push the last ones off the screen: the open one always shows.
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(on) { if (on) view.bringIntoView() }
    Row(
        Modifier.bringIntoViewRequester(view).fillMaxWidth().gamepadCard(open, selected = on).heightIn(min = 40.dp).semantics { selected = on }.padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GlyphIcon(entry.glyph, 20.dp, Color.White)
        Text(entry.label, color = Color.White, fontSize = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun InGame(tools: GamePrefs, onOverlayPermission: () -> Unit) {
    if (!canDrawOverGames()) {
        OptionRow(
            "Menu lateral no jogo", onOverlayPermission, "Permitir",
            "O menu e o editor de toques precisam de permissão para aparecer sobre os jogos.", opens = true,
        )
    } else {
        OptionRow(
            "Menu lateral no jogo", tools::toggleSideMenu, onOff(tools.sideMenu),
            "Uma barrinha na borda direita abre FPS, temperatura e bateria sem sair do jogo.",
        )
    }
    if (Build.VERSION.SDK_INT >= 33) {
        var asked by remember { mutableStateOf(false) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked = true }
        val granted = LocalContext.current.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted && !asked) {
            OptionRow(
                "Atalhos na barra do Android", { request.launch(Manifest.permission.POST_NOTIFICATIONS) }, "Permitir",
                "Um aviso troca o painel e posiciona toques sem sair do jogo.",
            )
        }
    }
}

/** The connected TV in words, followed live. */
@Composable
private fun rememberTv(): String? {
    val context = LocalContext.current
    var tv by remember { mutableStateOf(tvOf(context)?.describe()) }
    DisposableEffect(context) {
        val displays = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) = onDisplayChanged(id)
            override fun onDisplayRemoved(id: Int) = onDisplayChanged(id)
            override fun onDisplayChanged(id: Int) {
                tv = tvOf(context)?.describe()
            }
        }
        displays.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        onDispose { displays.unregisterDisplayListener(listener) }
    }
    return tv
}

/** Asked again every time the person comes back from Android's settings. */
@Composable
private fun canDrawOverGames(): Boolean {
    val context = LocalContext.current
    val state by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    return remember(state) { Settings.canDrawOverlays(context) }
}

/** Android's own pages; each action exists since long before our minSdk. */
private val SYSTEM_PAGES = listOf(
    "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
    "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
    "Som" to Settings.ACTION_SOUND_SETTINGS,
    "Tela" to Settings.ACTION_DISPLAY_SETTINGS,
    "Todos os ajustes do Android" to Settings.ACTION_SETTINGS,
)

/** The folders in use; picking one offers to take it out. */
private fun folderList(library: Library, ask: (Question) -> Unit) = Question(
    "Pastas da biblioteca", "Escolha uma para tirar da biblioteca.",
    library.folders.map { folder ->
        Choice(folderName(folder)) {
            ask(
                Question(
                    "Tirar esta pasta da biblioteca?",
                    "${folderName(folder)}\nOs arquivos continuam no lugar; os jogos só deixam de aparecer aqui.",
                    listOf(Choice("Cancelar") {}, Choice("Tirar da biblioteca") { library.removeFolder(folder) }),
                ),
            )
        }
    } + Choice("Fechar") {},
)

/** "…/tree/primary%3AROMs" → "Interno / ROMs". */
private fun folderName(tree: String): String {
    val id = android.net.Uri.decode(tree.substringAfterLast("/tree/"))
    val volume = if (id.startsWith("primary:")) "Interno" else "Cartão SD"
    return "$volume / ${id.substringAfter(':')}"
}
