package org.valhallaos.launcher.supervisor

import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * The colours of the whole screen, games and videos too, through LineageOS's
 * LiveDisplay. The display chip does it: on the Odin (31/12/2026) no layer went to
 * the GPU with both in effect. The settings survive a restart by themselves.
 */
class ScreenColor(private val resolver: ContentResolver) {

    enum class Vivid(val label: String, val saturation: Float) {
        ORIGINAL("Original", 0f), MORE("Mais vivas", .12f), MOST("Muito vivas", .24f)
    }

    enum class Tone(val label: String, val rgb: String) {
        ORIGINAL("Original", "1.0 1.0 1.0"), WARM("Quente", "1.0 0.96 0.88"), WARMER("Mais quente", "1.0 0.93 0.78")
    }

    /** False outside LineageOS, and then nothing shows. */
    val available = runCatching { resolver.query(SYSTEM, NAME, null, null, null)?.use { true } }.getOrNull() == true

    private var vividIndex by mutableIntStateOf(vividOf(read(PICTURE)))
    private var toneIndex by mutableIntStateOf(toneOf(read(COLOR)))

    val vivid get() = Vivid.entries.getOrNull(vividIndex)?.label ?: OTHER
    val tone get() = Tone.entries.getOrNull(toneIndex)?.label ?: OTHER

    fun nextVivid() {
        val next = Vivid.entries[(vividIndex + 1) % Vivid.entries.size]
        // Screen mode, then hue, saturation, intensity, contrast and threshold.
        write(PICTURE, "0:0.0|${next.saturation}|0.0|0.0|0.0")
        vividIndex = vividOf(read(PICTURE))
    }

    fun nextTone() {
        write(COLOR, Tone.entries[(toneIndex + 1) % Tone.entries.size].rgb)
        toneIndex = toneOf(read(COLOR))
    }

    private fun read(name: String): String? = runCatching {
        resolver.query(SYSTEM, NAME, "name=?", arrayOf(name), null)?.use { if (it.moveToFirst()) it.getString(1) else null }
    }.getOrNull()

    private fun write(name: String, value: String) {
        runCatching { resolver.insert(SYSTEM, ContentValues().apply { put("name", name); put("value", value) }) }
    }

    /** -1: a value of someone else's, which the next press replaces by the original. */
    private fun vividOf(text: String?): Int {
        if (text.isNullOrEmpty()) return 0
        val saturation = text.substringAfter(':').split('|').getOrNull(1)?.toFloatOrNull() ?: return -1
        return Vivid.entries.indexOfFirst { kotlin.math.abs(it.saturation - saturation) < .005f }
    }

    private fun toneOf(text: String?): Int {
        if (text.isNullOrEmpty()) return 0
        val rgb = text.split(' ').map { it.toFloatOrNull() }
        return Tone.entries.indexOfFirst { it.rgb.split(' ').map(String::toFloat) == rgb }
    }

    companion object {
        internal val SYSTEM: Uri = Uri.parse("content://lineagesettings/system")
        private val NAME = arrayOf("name", "value")
        internal const val PICTURE = "display_picture_adjustment"
        internal const val COLOR = "display_color_adjustment"
        private const val OTHER = "Outra"
    }
}
