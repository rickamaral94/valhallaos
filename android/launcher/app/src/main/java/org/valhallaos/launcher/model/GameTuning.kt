package org.valhallaos.launcher.model

import org.json.JSONException
import org.json.JSONObject

enum class HudMode(val label: String) { OFF("desligado"), SIMPLE("simples"), FULL("completo") }

/**
 * What one game asks of the processor. Obeyed by valhallad, or by stock/scripts/teto.sh
 * on AYN's firmware, only in Ultra and with the game in front; the graphics keep
 * Ultra's speed. The order is the [code] both of them know. Measured on the Odin, 28/12/2026.
 */
enum class CpuPlan(val label: String, val detail: String) {
    NORMAL("Normal", "O Ultra decide sozinho."),
    /** Red Dead: its 23.5 FPS with 7% less power. Mario Odyssey, already at 60: only spends more. */
    BOOST("Impulso", "Para jogo que não chega na velocidade certa. Gasta e esquenta mais."),
    /** Balanceado's ceilings. BOTW, held back by the graphics: same 51 FPS. */
    SAVER("Econômico", "Teto do Balanceado. Para jogo limitado pela placa de vídeo."),
    /** Eco's ceilings. TOTK in a cave: 60 FPS with 12-15% less power standing, but 54-56 walking. */
    LOWEST("Mais econômico", "Teto do Eco. Se o jogo ficar lento, use Econômico."),
    /** Floor of 2.0 GHz on the middle cores. Link's Awakening: from 40-47 to 60 FPS. */
    STEADY("Firme", "Não deixa o processador desacelerar demais. Para jogo que oscila sem esquentar."),
    ;

    val code: Int get() = ordinal
}

/** Place on the screen as the person sees it, 0 to [MAX] on both axes. */
data class Spot(val x: Int, val y: Int) {
    companion object {
        const val MAX = 10_000
    }
}

/**
 * What one game asks of the console besides its energy mode. Button names are
 * the ones `valhalla-input` knows (supervisor/src/input_map.cpp).
 */
data class GameTuning(
    val hud: HudMode = HudMode.OFF,
    val turbo: Set<String> = emptySet(),
    val turboHz: Int = 12,
    /** Button name to the place it touches. */
    val touch: Map<String, Spot> = emptyMap(),
    /** Left stick as a finger on the game's own virtual stick. */
    val move: Spot? = null,
    /** Right stick as a finger that drags the camera. */
    val look: Spot? = null,
    /** Null: what HeavyGames knows about this game. */
    val cpu: CpuPlan? = null,
) {
    val touches: Int get() = touch.size + listOfNotNull(move, look).size
    val usesInput: Boolean get() = turbo.isNotEmpty() || touches > 0
    val isDefault: Boolean get() = hud == HudMode.OFF && !usesInput && cpu == null

    /** The request for `valhalla-input`; null when there is nothing to ask. */
    fun plan(rotation: Int): String? {
        if (!usesInput) return null
        return buildList {
            add("rot=$rotation")
            if (turbo.isNotEmpty()) add("hz=$turboHz turbo=${turbo.joinToString(",")}")
            if (touch.isNotEmpty()) add("touch=" + touch.entries.joinToString(",") { (b, s) -> "$b@${s.x}:${s.y}" })
            move?.let { add("move=${it.x}:${it.y}:$MOVE_RADIUS") }
            look?.let { add("look=${it.x}:${it.y}:$LOOK_RADIUS") }
        }.joinToString(" ")
    }

    fun save(): String = JSONObject()
        .put("hud", hud.name)
        .put("turbo", turbo.joinToString(","))
        .put("hz", turboHz)
        .put("touch", JSONObject().also { o -> touch.forEach { (b, s) -> o.put(b, s.text()) } })
        .putOpt("move", move?.text())
        .putOpt("look", look?.text())
        .putOpt("plan", cpu?.name)
        .toString()

    companion object {
        val TURBO_BUTTONS = listOf("a", "b", "x", "y", "lb", "rb", "lt", "rt")
        val BUTTONS = TURBO_BUTTONS + listOf("l3", "r3", "up", "down", "left", "right", "select", "start")
        val TURBO_RATES = listOf(8, 12, 16, 20, 30)
        private const val MOVE_RADIUS = 900
        private const val LOOK_RADIUS = 2_000

        /** Unknown or damaged pieces are dropped, never guessed. */
        fun parse(text: String): GameTuning = try {
            val o = JSONObject(text)
            val touch = o.optJSONObject("touch")
            GameTuning(
                hud = HudMode.entries.firstOrNull { it.name == o.optString("hud") } ?: HudMode.OFF,
                turbo = o.optString("turbo").split(',').filter { it in TURBO_BUTTONS }.toSet(),
                turboHz = o.optInt("hz").takeIf { it in TURBO_RATES } ?: 12,
                touch = BUTTONS.mapNotNull { b -> spot(touch?.optString(b))?.let { b to it } }.toMap(),
                move = spot(o.optString("move")),
                look = spot(o.optString("look")),
                // Before 0.33.0 it was "cpu", with NORMAL for "nothing chosen"; before 0.22.0, "boost".
                cpu = plan(o.optString("plan")) ?: plan(o.optString("cpu")).takeIf { it != CpuPlan.NORMAL }
                    ?: CpuPlan.BOOST.takeIf { o.optBoolean("boost") },
            )
        } catch (e: JSONException) {
            GameTuning()
        }

        private fun plan(name: String) = CpuPlan.entries.firstOrNull { it.name == name }

        private fun Spot.text() = "$x:$y"

        private fun spot(text: String?): Spot? {
            val parts = text.orEmpty().split(':').map { it.toIntOrNull() ?: return null }
            return if (parts.size == 2 && parts.all { it in 0..Spot.MAX }) Spot(parts[0], parts[1]) else null
        }
    }
}

/** The fan's own curve: percent from each of [TEMPS] on. */
object FanCurves {
    val TEMPS = listOf(40, 50, 60, 70, 80)
    val START = listOf(20, 30, 50, 75, 100)

    fun save(percents: List<Int>): String = TEMPS.zip(percents).joinToString(",") { (c, p) -> "$c:$p" }

    /** Null when the daemon follows the mode, or has a curve made elsewhere. */
    fun parse(text: String): List<Int>? {
        val points = text.split(',').map { it.substringBefore(':').toIntOrNull() to it.substringAfter(':').toIntOrNull() }
        return if (points.map { it.first } == TEMPS) points.map { it.second ?: return null } else null
    }

    /** One step up on point [index], back to 0 after 100. Hotter is never slower. */
    fun step(percents: List<Int>, index: Int): List<Int> {
        val value = if (percents[index] >= 100) 0 else (percents[index] / 10 + 1) * 10
        return percents.mapIndexed { i, p ->
            when {
                i == index -> value
                i > index -> maxOf(p, value)
                else -> minOf(p, value)
            }
        }
    }
}
