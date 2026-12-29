package org.valhallaos.launcher.console

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The equalizer of the Portal's own speakers, approved by ear on AYN's firmware
 * (android/som). It only lowers, so it never distorts. Headphones and the TV get
 * the sound as it is, and so does a heavy game: with any effect on the whole mix
 * Android refuses the fast path and sound arrives 46 to 90 ms later (Odin,
 * 28/12/2026). Main thread.
 */
class Speakers(context: Context, private val make: () -> AudioEffect = ::equalizer) {
    private val audio = context.getSystemService(AudioManager::class.java)
    /** Readable before the first PIN: the process starts earlier than that. */
    private val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences("sound", Context.MODE_PRIVATE)
    private val main = Handler(Looper.getMainLooper())
    private var effect: AudioEffect? = null

    var on by mutableStateOf(prefs.getBoolean("equalizer", true))
        private set

    /** A game that needs its sound at once is in front. */
    var direct = false
        set(value) {
            field = value
            follow()
        }

    fun start() = audio.registerAudioDeviceCallback(object : AudioDeviceCallback() { // tells the present ones first
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = follow()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = follow()
    }, main)

    fun toggle() {
        on = !on
        prefs.edit().putBoolean("equalizer", on).apply()
        follow()
    }

    private fun follow() {
        val wanted = on && !direct && audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).none { it.type in ELSEWHERE }
        if (!wanted) {
            effect?.release()
            effect = null
        } else if (effect == null) {
            effect = try {
                make().also { made ->
                    // Android's sound service restarted, or another app took over.
                    made.setControlStatusListener { _, ours -> if (!ours) main.post { again(made) } }
                    made.enabled = true
                }
            } catch (e: RuntimeException) { // refused, or this Android has no such effect
                Log.w("Valhalla", "no equalizer", e)
                null
            }
        }
    }

    private fun again(lost: AudioEffect) {
        if (effect !== lost) return
        lost.release()
        effect = null
        main.postDelayed(::follow, RETRY_MS)
    }

    internal companion object {
        /** Everything that is not a speaker of the console: wire, USB, Bluetooth, HDMI, dock. */
        val ELSEWHERE = setOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 22, 23, 26, 27, 29, 30)
        private const val RETRY_MS = 2_000L
        private const val BANDS = 32
        /** Four blocks of 1024. With shorter ones video lost samples and crackled (Odin, 29/12/2026). */
        private const val FRAME_MS = 21f

        /** Hz to dB: less tin, bass in front. The same as android/som/som-suave.cfg. */
        private val CURVE = listOf(
            100 to -4, 125 to -2, 160 to 0, 315 to 0, 500 to -2, 800 to -3, 1250 to -4, 2000 to -6,
            3150 to -7, 4000 to -6, 6300 to -4, 10000 to -3, 16000 to -3,
        )

        /** Straight lines between the points, on the ear's own scale. */
        fun gain(hz: Double): Double {
            val after = CURVE.indexOfFirst { it.first >= hz }
            if (after == 0) return CURVE.first().second.toDouble()
            if (after < 0) return CURVE.last().second.toDouble()
            val (f0, g0) = CURVE[after - 1]
            val (f1, g1) = CURVE[after]
            return g0 + (g1 - g0) * ln(hz / f0) / ln(f1.toDouble() / f0)
        }

        private fun edge(band: Int) = 60 * (20_000 / 60.0).pow(band / BANDS.toDouble())

        private fun equalizer(): AudioEffect {
            val eq = DynamicsProcessing.Eq(true, true, BANDS)
            for (i in 0 until BANDS) {
                eq.setBand(i, DynamicsProcessing.EqBand(true, edge(i + 1).toFloat(), gain(sqrt(edge(i) * edge(i + 1))).toFloat()))
            }
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, BANDS, false, 0, false, 0, false,
            ).setPreferredFrameDuration(FRAME_MS).build()
            config.setPreEqAllChannelsTo(eq)
            return DynamicsProcessing(Int.MAX_VALUE, 0, config) // 0: the whole mix
        }
    }
}
