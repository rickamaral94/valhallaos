package org.valhallaos.launcher.console

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.valhallaos.launcher.ui.Hint
import org.valhallaos.launcher.ui.Note
import org.valhallaos.launcher.ui.PAGE_MARGIN
import org.valhallaos.launcher.ui.PageTitle
import org.valhallaos.launcher.ui.tap
import org.valhallaos.launcher.ui.theme.ValhallaColors
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Every button of the Portal but the power one. M1 and M2 are C and Z until the person changes them. */
enum class PadButton(val label: String, vararg val codes: Int) {
    A("A", KeyEvent.KEYCODE_BUTTON_A), B("B", KeyEvent.KEYCODE_BUTTON_B),
    X("X", KeyEvent.KEYCODE_BUTTON_X), Y("Y", KeyEvent.KEYCODE_BUTTON_Y),
    UP("Cima", KeyEvent.KEYCODE_DPAD_UP), DOWN("Baixo", KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT("Esquerda", KeyEvent.KEYCODE_DPAD_LEFT), RIGHT("Direita", KeyEvent.KEYCODE_DPAD_RIGHT),
    L1("L1", KeyEvent.KEYCODE_BUTTON_L1), R1("R1", KeyEvent.KEYCODE_BUTTON_R1),
    L2("L2", KeyEvent.KEYCODE_BUTTON_L2), R2("R2", KeyEvent.KEYCODE_BUTTON_R2),
    L3("L3", KeyEvent.KEYCODE_BUTTON_THUMBL), R3("R3", KeyEvent.KEYCODE_BUTTON_THUMBR),
    SELECT("Select", KeyEvent.KEYCODE_BUTTON_SELECT), START("Start", KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU),
    HOME("Início", KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BUTTON_MODE), BACK("Voltar", KeyEvent.KEYCODE_BACK),
    VOLUME_UP("Volume +", KeyEvent.KEYCODE_VOLUME_UP), VOLUME_DOWN("Volume −", KeyEvent.KEYCODE_VOLUME_DOWN),
    M1("M1", KeyEvent.KEYCODE_BUTTON_C), M2("M2", KeyEvent.KEYCODE_BUTTON_Z),
}

/** One stick: where it is, and which of the four ends it has reached. */
data class PadStick(val at: Offset? = null, val ends: Set<String> = emptySet()) {
    val done get() = ends.size == 4

    /** How far from the middle, while nobody seems to be pushing it. */
    val rest get() = at?.let { hypot(it.x, it.y) }?.takeIf { it < RESTING }

    fun moved(x: Float, y: Float) = PadStick(
        Offset(x, y),
        ends + listOfNotNull(
            "esquerda".takeIf { x < -END }, "direita".takeIf { x > END }, "cima".takeIf { y < -END }, "baixo".takeIf { y > END },
        ),
    )

    private companion object {
        const val END = .9f
        const val RESTING = .3f
    }
}

/** What the system has recognised so far. */
class PadCheck {
    var seen by mutableStateOf(emptySet<PadButton>())
        private set
    var held by mutableStateOf(emptySet<PadButton>())
        private set
    var others by mutableStateOf(emptySet<String>())
        private set
    var left by mutableStateOf(PadStick())
        private set
    var right by mutableStateOf(PadStick())
        private set
    var leftTrigger by mutableStateOf(0f)
        private set
    var rightTrigger by mutableStateOf(0f)
        private set

    val done get() = seen.size + listOf(left, right).count { it.done }
    val total get() = PadButton.entries.size + 2

    fun key(code: Int, down: Boolean) {
        val button = PadButton.entries.firstOrNull { code in it.codes }
        if (button != null) return set(button, down)
        if (down) others = others + KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_")
    }

    fun set(button: PadButton, down: Boolean) {
        if (down) seen = seen + button
        held = if (down) held + button else held - button
    }

    fun axes(at: (Int) -> Float, rightX: Int, rightY: Int) {
        left = left.moved(at(MotionEvent.AXIS_X), at(MotionEvent.AXIS_Y))
        right = right.moved(at(rightX), at(rightY))
        val l2 = maxOf(at(MotionEvent.AXIS_LTRIGGER), at(MotionEvent.AXIS_BRAKE))
        val r2 = maxOf(at(MotionEvent.AXIS_RTRIGGER), at(MotionEvent.AXIS_GAS))
        across(PadButton.L2, leftTrigger, l2)
        across(PadButton.R2, rightTrigger, r2)
        leftTrigger = l2
        rightTrigger = r2
        val x = at(MotionEvent.AXIS_HAT_X)
        val y = at(MotionEvent.AXIS_HAT_Y)
        across(PadButton.LEFT, -hat.x, -x)
        across(PadButton.RIGHT, hat.x, x)
        across(PadButton.UP, -hat.y, -y)
        across(PadButton.DOWN, hat.y, y)
        hat = Offset(x, y)
    }

    private var hat = Offset.Zero

    /** Only a change counts: the same button may also arrive as a key. */
    private fun across(button: PadButton, before: Float, now: Float) {
        if ((before > .5f) != (now > .5f)) set(button, now > .5f)
    }

    /** Left in the middle of a press, its release never comes. */
    fun released() {
        held = emptySet()
    }
}

/**
 * Shows each button, stick and trigger as the system receives it. It takes them
 * all, so leaving is a held B, or a touch. Home never reaches an app: the
 * launcher hears of it and brings this page back once ([homePressed]).
 */
class PadTest : ComponentActivity() {
    private var ready by mutableStateOf<PadButton?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        setContent { ValhallaLauncherTheme { PadPage(check, ready, ::vibrate, { check = PadCheck() }, ::finish) } }
    }

    override fun onStart() {
        super.onStart()
        front = this
    }

    override fun onStop() {
        super.onStop()
        if (front === this) front = null
        check.released()
    }

    /** Both act on release: a B let go after this page closed would also close the one behind. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        if (event.repeatCount == 0) check.key(event.keyCode, down)
        val button = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> PadButton.A
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> PadButton.B
            else -> return true
        }
        val long = event.eventTime - event.downTime >= HOLD_MS && !event.isCanceled
        ready = button.takeIf { down && long }
        if (!down && long) if (button == PadButton.A) vibrate() else finish()
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK)) return super.dispatchGenericMotionEvent(event)
        // Most pads, the Portal's too, send the right stick as Z and RZ; the rest as RX and RY.
        val z = event.device?.let { it.getMotionRange(MotionEvent.AXIS_Z) != null } ?: true
        check.axes(
            event::getAxisValue,
            if (z) MotionEvent.AXIS_Z else MotionEvent.AXIS_RX, if (z) MotionEvent.AXIS_RZ else MotionEvent.AXIS_RY,
        )
        return true
    }

    @Suppress("DEPRECATION") // VibratorManager needs Android 12
    private fun vibrate() {
        val motor = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        motor.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    companion object {
        const val HOLD_MS = 1_200L
        private var check by mutableStateOf(PadCheck())
        private var front: PadTest? = null

        fun open(context: Context) {
            check = PadCheck()
            show(context)
        }

        private fun show(context: Context) = context.startActivity(Intent(context, PadTest::class.java))

        /** On Valhalla OS these two never reach an app either; [VolumeOverlay] gets them. */
        fun volume(adjustment: Int) {
            if (front == null) return
            check.set(PadButton.VOLUME_UP, adjustment == AudioManager.ADJUST_RAISE)
            check.set(PadButton.VOLUME_DOWN, adjustment == AudioManager.ADJUST_LOWER)
        }

        /** True when it was part of the test; the second press goes home, as always. */
        fun homePressed(context: Context): Boolean {
            if (front == null || PadButton.HOME in check.seen) return false
            Log.i("Valhalla", "home, in the controller test")
            check.key(KeyEvent.KEYCODE_HOME, true)
            check.released()
            show(context)
            return true
        }
    }
}

private val ROWS = listOf(
    "Botões" to listOf(PadButton.A, PadButton.B, PadButton.X, PadButton.Y),
    "Direcional" to listOf(PadButton.UP, PadButton.DOWN, PadButton.LEFT, PadButton.RIGHT),
    "Ombros e analógicos" to listOf(PadButton.L1, PadButton.R1, PadButton.L2, PadButton.R2, PadButton.L3, PadButton.R3),
    "Sistema" to listOf(PadButton.SELECT, PadButton.START, PadButton.HOME, PadButton.BACK),
    "Volume e traseiros" to listOf(PadButton.VOLUME_UP, PadButton.VOLUME_DOWN, PadButton.M1, PadButton.M2),
)

@Composable
internal fun PadPage(check: PadCheck, ready: PadButton?, onVibrate: () -> Unit, onRestart: () -> Unit, onLeave: () -> Unit) =
    Column(Modifier.fillMaxSize().background(ValhallaColors.Background).padding(top = 14.dp)) {
        val all = check.done == check.total
        PageTitle(
            "Testar controle",
            if (all) "Tudo reconhecido" else "${check.done} de ${check.total} reconhecidos",
            Modifier.padding(horizontal = PAGE_MARGIN),
        )
        Note(
            when {
                check.others.isNotEmpty() -> "Também recebido: ${check.others.joinToString()}"
                all -> "O sistema recebeu todos os botões e os dois analógicos."
                else -> "Aperte cada botão e gire os analógicos até a borda. O botão de ligar não entra no teste."
            },
            Modifier.padding(horizontal = PAGE_MARGIN),
        )
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = PAGE_MARGIN, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Side("Analógico esquerdo", check.left, "L2", check.leftTrigger)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                ROWS.forEach { (title, buttons) ->
                    Text(title, color = ValhallaColors.Muted, fontSize = 12.sp, lineHeight = 15.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        buttons.forEach { Key(it, it in check.held, it in check.seen) }
                    }
                }
            }
            Side("Analógico direito", check.right, "R2", check.rightTrigger)
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0x73020810)).height(36.dp).padding(horizontal = PAGE_MARGIN),
            horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Recomeçar", Modifier.tap("Recomeçar o teste", onRestart), color = ValhallaColors.Muted, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Hint("A", if (ready == PadButton.A) "Solte para vibrar" else "Segure: vibrar", Modifier.tap("Vibrar", onVibrate))
            Hint("B", if (ready == PadButton.B) "Solte para sair" else "Segure: sair", Modifier.tap("Sair do teste", onLeave))
        }
    }

@Composable
private fun RowScope.Key(button: PadButton, held: Boolean, seen: Boolean) = Box(
    Modifier.weight(1f).height(36.dp)
        .background(if (held) ValhallaColors.PlayBright else if (seen) ValhallaColors.PlayGreen else ValhallaColors.Panel)
        .border(1.dp, if (seen) Color.Transparent else ValhallaColors.Muted.copy(alpha = .35f))
        .semantics { contentDescription = "${button.label}: ${if (seen) "reconhecido" else "falta"}" },
    Alignment.Center,
) {
    Text(
        button.label, color = if (held) ValhallaColors.Background else if (seen) Color.White else ValhallaColors.Muted,
        fontSize = 13.sp, fontWeight = if (seen) FontWeight.Bold else FontWeight.Medium, maxLines = 1,
    )
}

@Composable
private fun Side(title: String, stick: PadStick, trigger: String, pulled: Float) =
    Column(Modifier.width(150.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Text("$trigger  ${percent(pulled)}", color = Color.White, fontSize = 13.sp)
        Box(Modifier.fillMaxWidth().height(12.dp).background(ValhallaColors.Panel)) {
            Canvas(Modifier.fillMaxSize()) { drawRect(ValhallaColors.PlayBright, size = size.copy(width = size.width * pulled.coerceIn(0f, 1f))) }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, color = Color.White, fontSize = 13.sp)
        Canvas(Modifier.size(130.dp)) {
            val reach = size.minDimension / 2 - 8.dp.toPx()
            drawCircle(ValhallaColors.Panel, reach)
            drawCircle(if (stick.done) ValhallaColors.PlayBright else ValhallaColors.Muted, reach, style = Stroke(2.dp.toPx()))
            drawCircle(ValhallaColors.Muted, 2.dp.toPx())
            val at = stick.at ?: Offset.Zero
            drawCircle(Color.White, 7.dp.toPx(), center + Offset(at.x.coerceIn(-1f, 1f) * reach, at.y.coerceIn(-1f, 1f) * reach))
        }
        val rest = stick.rest
        val far = rest != null && stick.done && rest > DRIFT
        Text(
            when {
                stick.at == null -> "Mova para testar"
                !stick.done -> "Falta: ${(listOf("cima", "baixo", "esquerda", "direita") - stick.ends).joinToString()}"
                rest == null -> "x ${percent(stick.at.x)}  y ${percent(stick.at.y)}"
                far -> "Solto, fica a ${percent(rest)} do centro. Calibre."
                else -> "Solto, fica a ${percent(rest)} do centro"
            },
            Modifier.height(34.dp), color = if (far) ValhallaColors.Warning else ValhallaColors.Muted, fontSize = 12.sp, lineHeight = 16.sp,
            textAlign = TextAlign.Center,
        )
    }

/** Past this, a stick nobody touches starts to walk in many games. */
private const val DRIFT = .15f

private fun percent(value: Float) = "${(abs(value) * 100).roundToInt()}%"
