package org.valhallaos.launcher.ui

import android.content.ContentResolver
import android.media.AudioManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.valhallaos.launcher.console.Bluetooth
import org.valhallaos.launcher.console.Network
import org.valhallaos.launcher.console.Pairing
import org.valhallaos.launcher.console.Security
import org.valhallaos.launcher.console.Wifi
import org.valhallaos.launcher.ui.theme.LocalAccent

/*
 * The launcher's own pages for what Android's settings do elsewhere. Only on
 * Valhalla OS (settingsTabs): they need a system app's permissions.
 */

@RequiresApi(31)
@Composable
internal fun WifiPage(pageFocus: FocusRequester, ask: (Question) -> Unit) {
    val context = LocalContext.current.applicationContext
    val wifi = remember { Wifi(context) }
    DisposableEffect(wifi) {
        wifi.start()
        onDispose(wifi::stop)
    }
    LaunchedEffect(wifi.on) {
        while (wifi.on) {
            wifi.scan()
            delay(SCAN_MS)
        }
    }
    var typing by remember { mutableStateOf<Network?>(null) }
    BackHandler(typing != null) { typing = null }
    typing?.let { network ->
        var password by remember(network.name) { mutableStateOf("") }
        Note("Senha de ${network.name}", color = Color.White)
        PadKeyboard(password, { password = it }, 63, pageFocus, "Conectar", password.length >= 8) {
            wifi.join(network, password)
            typing = null
        }
        return
    }

    // Back from the keyboard, whose keys took the focus away with them.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { pageFocus.requestFocus() }
    }

    fun choose(network: Network) = when {
        network.connected || network.known -> ask(
            Question(
                network.name, if (network.connected) "Conectado." else null,
                listOfNotNull(
                    Choice("Conectar") { wifi.join(network) }.takeIf { !network.connected },
                    Choice("Digitar a senha de novo") { typing = network }.takeIf { !network.connected && network.security != Security.OPEN },
                    Choice("Esquecer esta rede") { wifi.forget(network) },
                    Choice("Cancelar") {},
                ),
                start = if (network.connected) 1 else 0,
            ),
        )
        network.security == Security.OPEN -> wifi.join(network)
        network.security == Security.OTHER -> ask(
            Question(network.name, "Esta rede pede usuário ou usa uma proteção antiga. O launcher ainda não conecta nesse tipo.", listOf(Choice("Entendi") {})),
        )
        else -> typing = network
    }

    OptionRow("Wi-Fi", wifi::toggle, if (wifi.on) "Ligado" else "Desligado", focus = pageFocus)
    if (wifi.notice.isNotEmpty()) Note(wifi.notice, Modifier.padding(vertical = 6.dp), Color.White)
    if (wifi.on && wifi.networks.isEmpty()) Note("Procurando redes…", Modifier.padding(vertical = 6.dp))
    wifi.networks.forEach { network ->
        key(network.name) {
            OptionRow(
                network.name, { choose(network) },
                when {
                    network.connected -> "✓ Conectado"
                    network.known -> "Salva"
                    else -> SIGNAL[network.level.coerceIn(0, 4)]
                },
                if (network.security == Security.OPEN) "Sem senha" else null,
            )
        }
    }
}

@Composable
internal fun BluetoothPage(pageFocus: FocusRequester, ask: (Question) -> Unit) {
    val context = LocalContext.current.applicationContext
    val asking by rememberUpdatedState(ask)
    val bluetooth = remember { Bluetooth(context) { asking(it.question()) } }
    DisposableEffect(bluetooth) {
        bluetooth.start()
        onDispose(bluetooth::stop)
    }
    OptionRow("Bluetooth", bluetooth::toggle, if (bluetooth.on) "Ligado" else "Desligado", focus = pageFocus)
    if (!bluetooth.on) return
    OptionRow("Procurar aparelhos", bluetooth::search, if (bluetooth.searching) "Procurando…" else "", "Deixe o controle ou o fone em modo de pareamento.")
    if (bluetooth.notice.isNotEmpty()) Note(bluetooth.notice, Modifier.padding(vertical = 6.dp), Color.White)
    bluetooth.gadgets.forEach { gadget ->
        key(gadget.address) {
            OptionRow(
                gadget.name,
                {
                    if (!gadget.paired) bluetooth.choose(gadget) else ask(
                        Question(
                            gadget.name, null,
                            listOf(
                                Choice(if (gadget.connected) "Desconectar" else "Conectar") { bluetooth.choose(gadget) },
                                Choice("Esquecer este aparelho") { bluetooth.forget(gadget) },
                                Choice("Cancelar") {},
                            ),
                        ),
                    )
                },
                if (gadget.connected) "✓ Conectado" else if (gadget.paired) "Pareado" else "Parear", gadget.kind.label,
            )
        }
    }
}

private fun Pairing.question() = Question(
    "Parear com $name?", code?.let { "Confira se o outro aparelho mostra $it." },
    listOf(Choice("Parear") { answer(true) }, Choice("Não parear") { answer(false) }),
)

@Composable
internal fun SoundPage(pageFocus: FocusRequester) {
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    VOLUMES.forEachIndexed { index, (label, stream) ->
        val min = audio.getStreamMinVolume(stream)
        val max = audio.getStreamMaxVolume(stream)
        var now by remember { mutableIntStateOf(audio.getStreamVolume(stream)) }
        LevelRow(label, (now - min) * 100 / (max - min).coerceAtLeast(1), pageFocus.takeIf { index == 0 }) { step ->
            // Without the flag Android draws no slider of its own on top.
            runCatching { audio.setStreamVolume(stream, (now + step).coerceIn(min, max), 0) }
            now = audio.getStreamVolume(stream)
        }
    }
}

/** What the volume keys do while the launcher is showing, in place of Android's panel. */
@Composable
internal fun VolumeBar(gamepad: GamepadRouter, modifier: Modifier) {
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableIntStateOf(0) }
    var presses by remember { mutableIntStateOf(0) }
    var showing by remember { mutableStateOf(false) }
    DisposableEffect(gamepad) {
        gamepad.onVolume = { step ->
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (step > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
            level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            showing = true
            presses++
        }
        onDispose { gamepad.onVolume = null }
    }
    LaunchedEffect(presses) {
        delay(VOLUME_MS)
        showing = false
    }
    if (!showing) return
    Column(
        modifier.padding(end = PAGE_MARGIN).background(Color(0xF014293D), RoundedCornerShape(CORNER)).padding(horizontal = 12.dp, vertical = 14.dp)
            .semantics { contentDescription = "Volume ${level * 100 / max}%" },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("${level * 100 / max}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.width(6.dp).height(150.dp).background(Color(0xFF0A1B2B), RoundedCornerShape(3.dp)), Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(level / max.toFloat()).background(LocalAccent.current, RoundedCornerShape(3.dp)))
        }
        GlyphIcon(Glyph.SOUND, 18.dp, Color.White)
    }
}

@Composable
internal fun ScreenPage(pageFocus: FocusRequester) {
    val resolver = LocalContext.current.contentResolver
    var light by remember { mutableIntStateOf(resolver.number(Settings.System.SCREEN_BRIGHTNESS, 128)) }
    var sleep by remember { mutableIntStateOf(resolver.number(Settings.System.SCREEN_OFF_TIMEOUT, 60_000)) }
    LevelRow("Brilho", (light * 100 + 127) / 255, pageFocus) { step ->
        val wanted = (((light * 100 + 127) / 255 + step * 5).coerceIn(2, 100) * 255 + 50) / 100
        runCatching {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, wanted)
        }
        light = resolver.number(Settings.System.SCREEN_BRIGHTNESS, light)
    }
    OptionRow("Apagar a tela sem uso", {
        val next = SLEEP.firstOrNull { it > sleep } ?: SLEEP.first()
        runCatching { Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, next) }
        sleep = resolver.number(Settings.System.SCREEN_OFF_TIMEOUT, sleep)
    }, if (sleep < 60_000) "${sleep / 1000} s" else "${sleep / 60_000} min")
    Note("A taxa da tela fica em Energia, no menu.", Modifier.padding(top = 8.dp))
}

private fun ContentResolver.number(name: String, otherwise: Int) = Settings.System.getInt(this, name, otherwise)

/** A level that left and right change; touch uses its two ends. */
@Composable
private fun LevelRow(label: String, percent: Int, focus: FocusRequester?, change: (step: Int) -> Unit) = Row(
    Modifier.fillMaxWidth()
        .onPreviewKeyEvent {
            val step = when (it.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                else -> return@onPreviewKeyEvent false
            }
            if (it.type == KeyEventType.KeyDown) change(step)
            true
        }
        .gamepadCard({}, focus).heightIn(min = 50.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Text(label, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    Text("−", Modifier.tap("Menos: $label") { change(-1) }.padding(horizontal = 12.dp), color = Color.White, fontSize = 22.sp)
    Box(Modifier.width(220.dp).height(6.dp).background(Color(0xFF0A1B2B), RoundedCornerShape(3.dp))) {
        Box(Modifier.fillMaxWidth(percent.coerceIn(0, 100) / 100f).fillMaxHeight().background(Color.White, RoundedCornerShape(3.dp)))
    }
    Text("+", Modifier.tap("Mais: $label") { change(1) }.padding(horizontal = 12.dp), color = Color.White, fontSize = 22.sp)
    Text("$percent%", Modifier.width(48.dp), color = Color(0xFFD5E4EF), fontSize = 14.sp)
}

private const val VOLUME_MS = 1_500L
private const val SCAN_MS = 15_000L
private val SIGNAL = listOf("Sinal muito fraco", "Sinal fraco", "Sinal médio", "Sinal bom", "Sinal ótimo")
private val SLEEP = listOf(1, 2, 5, 10, 30).map { it * 60_000 }
private val VOLUMES = listOf("Jogos e vídeos" to AudioManager.STREAM_MUSIC, "Avisos" to AudioManager.STREAM_NOTIFICATION, "Alarmes" to AudioManager.STREAM_ALARM)
