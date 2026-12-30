package org.valhallaos.launcher.console

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.audiopolicy.AudioPolicy
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import org.valhallaos.launcher.R

/**
 * The volume keys and their bar, over the launcher and the games alike. Android
 * hands the keys over (rom/overlay makes it willing to) and takes them back, with
 * its own panel, if this process ends. Its warning about loud headphones stays.
 */
@RequiresApi(31)
class VolumeOverlay(private val app: Context) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val hide = Runnable(::fade)
    private val main = Handler(Looper.getMainLooper())
    internal var bar: Bar? = null
        private set

    fun start() {
        try {
            val keys = object : AudioPolicy.AudioPolicyVolumeCallback() {
                override fun onVolumeAdjustment(adjustment: Int) = key(adjustment)
            }
            val policy = AudioPolicy.Builder(app).setLooper(Looper.getMainLooper()).setAudioPolicyVolumeCallback(keys).build()
            val result = AudioManager::class.java.getMethod("registerAudioPolicy", AudioPolicy::class.java).invoke(audio, policy)
            if (result != 0) Log.w("Valhalla", "Android keeps the volume keys: $result")
        } catch (e: ReflectiveOperationException) {
            Log.w("Valhalla", "Android keeps the volume keys", e)
        } catch (e: LinkageError) {
            Log.w("Valhalla", "Android keeps the volume keys", e)
        }
    }

    /** [adjustment] is AudioManager.ADJUST_*; zero is a key let go. */
    internal fun key(adjustment: Int) {
        PadTest.volume(adjustment)
        if (adjustment == AudioManager.ADJUST_SAME) return
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, adjustment, 0)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        show(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max)
        presses++
    }

    private fun show(percent: Int) {
        if (!Settings.canDrawOverlays(app)) return
        val bar = bar ?: attach() ?: return
        bar.animate().cancel()
        bar.alpha = 1f
        bar.percent = percent
        main.removeCallbacks(hide)
        main.postDelayed(hide, SHOWN_MS)
    }

    private fun attach(): Bar? {
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val there = app.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val dp = there.resources.displayMetrics.density
        val place = WindowManager.LayoutParams(
            (44 * dp).toInt(), (212 * dp).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = (20 * dp).toInt()
            title = "Volume"
        }
        return try {
            Bar(there).also {
                there.getSystemService(WindowManager::class.java).addView(it, place)
                bar = it
            }
        } catch (e: RuntimeException) {
            Log.w("Valhalla", "volume bar", e)
            null
        }
    }

    /** The window goes too: an idle one over a game would cost a layer. */
    private fun fade() {
        val old = bar ?: return
        old.animate().alpha(0f).setDuration(FADE_MS).setListener(object : AnimatorListenerAdapter() {
            private var stopped = false
            override fun onAnimationCancel(animation: Animator) { stopped = true }
            override fun onAnimationEnd(animation: Animator) {
                old.animate().setListener(null)
                if (stopped || bar !== old) return
                bar = null
                old.context.getSystemService(WindowManager::class.java).removeView(old)
            }
        })
    }

    @SuppressLint("ViewConstructor")
    internal class Bar(context: Context) : View(context) {
        var percent = 0
            set(value) {
                field = value
                contentDescription = "Volume $value%"
                invalidate()
            }
        private val dp = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 13 * dp
            typeface = Typeface.create(ResourcesCompat.getFont(context, R.font.figtree), Typeface.BOLD)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            block(canvas, 0f, 0f, w, h, 6 * dp, PANEL)
            paint.color = Color.WHITE
            canvas.drawText("$percent", w / 2, 27 * dp, paint)
            val top = 40 * dp
            val bottom = h - 16 * dp
            val left = w / 2 - 3 * dp
            block(canvas, left, top, left + 6 * dp, bottom, 3 * dp, TRACK)
            if (percent > 0) block(canvas, left, bottom - (bottom - top) * percent / 100, left + 6 * dp, bottom, 3 * dp, LEVEL)
        }

        private fun block(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, corner: Float, color: Int) {
            paint.color = color
            canvas.drawRoundRect(left, top, right, bottom, corner, corner, paint)
        }
    }

    companion object {
        /** For the sound page, which shows the same number. */
        var presses by mutableIntStateOf(0)
            private set

        private const val SHOWN_MS = 1_500L
        private const val FADE_MS = 160L
        private const val PANEL = 0xF014293D.toInt()
        private const val TRACK = 0xFF0A1B2B.toInt()
        private const val LEVEL = 0xFF6FE7F5.toInt()
    }
}
