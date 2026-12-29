package org.valhallaos.launcher.ui

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.valhallaos.launcher.console.Zone

/** The first page of a new console, in place of Android's assistants. Everything on it is optional. */
@Composable
internal fun WelcomeScreen(
    wifi: Boolean,
    onWifi: () -> Unit,
    folders: Int,
    pageFocus: FocusRequester,
    onGoogle: (() -> Unit)?,
    onAddFolder: () -> Unit,
    onDone: () -> Unit,
    ask: (Question) -> Unit,
) {
    LaunchedEffect(wifi) {
        withFrameNanos { }
        runCatching { pageFocus.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PAGE_MARGIN).padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (wifi && Build.VERSION.SDK_INT >= 31) {
            PageTitle("Wi-Fi", "B volta")
            WifiPage(pageFocus, ask)
            return@Column
        }
        PageTitle("Bem-vindo ao Valhalla OS")
        Note("Prepare o console. Tudo aqui pode ficar para depois, em Configurações.", Modifier.padding(bottom = 8.dp))
        OptionRow("Conectar ao Wi-Fi", onWifi, glyph = Glyph.WIFI, focus = pageFocus, opens = true)
        ZoneRow(ask)
        if (onGoogle != null) {
            OptionRow("Conta Google", onGoogle, "Opcional", "Só para baixar jogos da Play Store. A tela de entrada é do Google.", Glyph.APPS, opens = true)
        }
        OptionRow("Pasta de jogos", onAddFolder, if (folders == 0) "" else "✓ Adicionada", "Com uma subpasta por console: snes, ps2, switch…", Glyph.FOLDER, opens = true)
        PadButton("Começar a jogar", onDone, Modifier.padding(top = 8.dp), play = true)
    }
}

@Composable
internal fun ZoneRow(ask: (Question) -> Unit) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Zone.now()) }
    OptionRow(
        "Fuso horário",
        {
            ask(
                Question(
                    "Fuso horário", null,
                    Zone.entries.map { zone -> Choice(zone.label, if (zone.label == now) "✓ Ativo" else "") { if (zone.choose(context)) now = Zone.now() } },
                    Zone.entries.indexOfFirst { it.label == now }.coerceAtLeast(0),
                ),
            )
        },
        now, glyph = Glyph.SLIDERS, opens = true,
    )
}
