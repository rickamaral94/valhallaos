package org.valhallaos.launcher.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.Spot
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Drawn over the running game: touch a place, then press the button (or move
 * the stick) that should touch it. Plain views: this lives in a service window,
 * where Compose would need a lifecycle of its own.
 */
@SuppressLint("ViewConstructor")
class TouchEditor(
    context: Context,
    private var tuning: GameTuning,
    onSave: (GameTuning) -> Unit,
    onCancel: () -> Unit,
) : FrameLayout(context) {

    /** Where the next button goes. */
    private var target: Spot? = null
    private var dragging: String? = null
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setWillNotDraw(false)
        isFocusable = true
        isFocusableInTouchMode = true
        val bar = LinearLayout(context).apply {
            fun add(label: String, action: () -> Unit) = addView(
                Button(context).apply {
                    text = label
                    isFocusable = false // the controller's buttons are what is being mapped
                    setOnClickListener { action() }
                },
            )
            add("Salvar") { onSave(tuning) }
            add("Apagar este") { change { name -> without(name) } }
            add("Apagar todos") {
                tuning = tuning.copy(touch = emptyMap(), move = null, look = null)
                target = null
                invalidate()
            }
            add("Cancelar", onCancel)
        }
        addView(bar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
    }

    private fun places(): Map<String, Spot> = tuning.touch + listOfNotNull(
        tuning.move?.let { MOVE to it }, tuning.look?.let { LOOK to it },
    )

    private fun GameTuning.with(name: String, spot: Spot) = when (name) {
        MOVE -> copy(move = spot)
        LOOK -> copy(look = spot)
        else -> copy(touch = touch + (name to spot))
    }

    private fun without(name: String) = when (name) {
        MOVE -> tuning.copy(move = null)
        LOOK -> tuning.copy(look = null)
        else -> tuning.copy(touch = tuning.touch - name)
    }

    /** Applies [edit] to the marker under the target, if there is one. */
    private fun change(edit: (String) -> GameTuning) {
        val name = places().entries.firstOrNull { it.value == target }?.key ?: return
        tuning = edit(name)
        target = null
        invalidate()
    }

    internal fun assign(name: String) {
        val spot = target ?: return
        // A marker that was already there gives way to the new button.
        places().entries.firstOrNull { it.value == spot && it.key != name }?.let { tuning = without(it.key) }
        tuning = tuning.with(name, spot)
        target = null
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility") // positions, not a click
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val spot = Spot(
            (event.x / width * Spot.MAX).toInt().coerceIn(0, Spot.MAX),
            (event.y / height * Spot.MAX).toInt().coerceIn(0, Spot.MAX),
        )
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = places().entries.firstOrNull { (_, s) ->
                    hypot(px(s).first - event.x, px(s).second - event.y) < RADIUS_DP * density
                }?.key
                target = dragging?.let { places()[it] } ?: spot
            }
            MotionEvent.ACTION_MOVE -> dragging?.let {
                tuning = tuning.with(it, spot)
                target = spot
            } ?: run { target = spot }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = null
        }
        invalidate()
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val name = KEYS[event.keyCode] ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) assign(name)
        return true
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        fun at(axis: Int) = event.getAxisValue(axis)
        when {
            at(MotionEvent.AXIS_HAT_X) < -0.5f -> assign("left")
            at(MotionEvent.AXIS_HAT_X) > 0.5f -> assign("right")
            at(MotionEvent.AXIS_HAT_Y) < -0.5f -> assign("up")
            at(MotionEvent.AXIS_HAT_Y) > 0.5f -> assign("down")
            maxOf(at(MotionEvent.AXIS_LTRIGGER), at(MotionEvent.AXIS_BRAKE)) > 0.6f -> assign("lt")
            maxOf(at(MotionEvent.AXIS_RTRIGGER), at(MotionEvent.AXIS_GAS)) > 0.6f -> assign("rt")
            hypot(at(MotionEvent.AXIS_X), at(MotionEvent.AXIS_Y)) > 0.7f -> assign(MOVE)
            maxOf(abs(at(MotionEvent.AXIS_Z)), abs(at(MotionEvent.AXIS_RZ))) > 0.7f -> assign(LOOK)
        }
        return true
    }

    private fun px(s: Spot) = s.x * width / Spot.MAX.toFloat() to s.y * height / Spot.MAX.toFloat()

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0x99000000.toInt())
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 15 * density
        paint.color = Color.WHITE
        val hint = if (target == null) {
            "Toque onde o jogo tem um botão na tela."
        } else {
            "Agora aperte o botão do controle, ou mova o analógico, que vai tocar aqui."
        }
        canvas.drawText(hint, width / 2f, height - 24 * density, paint)
        val markers = places()
        markers.forEach { (name, spot) -> marker(canvas, spot, LABELS[name] ?: name.uppercase(), spot == target) }
        target?.takeIf { it !in markers.values }?.let { marker(canvas, it, "?", true) }
    }

    private fun marker(canvas: Canvas, spot: Spot, label: String, selected: Boolean) {
        val (x, y) = px(spot)
        paint.color = if (selected) 0xFF2FBF71.toInt() else 0xCC243B8F.toInt()
        canvas.drawCircle(x, y, RADIUS_DP * density, paint)
        paint.color = Color.WHITE
        canvas.drawText(label, x, y + 5 * density, paint)
    }

    private companion object {
        const val RADIUS_DP = 24
        const val MOVE = "move"
        const val LOOK = "look"
        val LABELS = mapOf(
            MOVE to "Analóg. E", LOOK to "Analóg. D", "up" to "↑", "down" to "↓", "left" to "←", "right" to "→",
        )
        val KEYS = mapOf(
            KeyEvent.KEYCODE_BUTTON_A to "a", KeyEvent.KEYCODE_BUTTON_B to "b",
            KeyEvent.KEYCODE_BUTTON_X to "x", KeyEvent.KEYCODE_BUTTON_Y to "y",
            KeyEvent.KEYCODE_BUTTON_L1 to "lb", KeyEvent.KEYCODE_BUTTON_R1 to "rb",
            KeyEvent.KEYCODE_BUTTON_L2 to "lt", KeyEvent.KEYCODE_BUTTON_R2 to "rt",
            KeyEvent.KEYCODE_BUTTON_THUMBL to "l3", KeyEvent.KEYCODE_BUTTON_THUMBR to "r3",
            KeyEvent.KEYCODE_BUTTON_SELECT to "select", KeyEvent.KEYCODE_BUTTON_START to "start",
            KeyEvent.KEYCODE_DPAD_UP to "up", KeyEvent.KEYCODE_DPAD_DOWN to "down",
            KeyEvent.KEYCODE_DPAD_LEFT to "left", KeyEvent.KEYCODE_DPAD_RIGHT to "right",
        )
    }
}
