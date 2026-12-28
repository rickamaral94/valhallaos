package org.valhallaos.launcher.game

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.data.HeavyGames
import org.valhallaos.launcher.data.InstalledAppsRepository
import org.valhallaos.launcher.data.debugNote
import org.valhallaos.launcher.model.CpuPlan
import java.io.File
import kotlin.math.roundToInt

/**
 * Ends apps that are idle in the background. This Android ignores such a
 * request from any app, so the Ponte hands the list to stock/scripts/teto.sh,
 * whose "am kill" never touches what is on screen, playing sound or in use.
 * Games and emulators are left alone here: one may hold unsaved progress.
 * teto.sh then gives back the memory that the video driver kept from the last
 * game: 4 GB after Ocarina of Time (relatorio of 28/12/2026).
 * Returns what to tell the person, from the memory measured before and after.
 */
suspend fun freeMemory(context: Context): String = withContext(Dispatchers.IO) {
    val system = context.getSystemService(ActivityManager::class.java)
    fun available() = ActivityManager.MemoryInfo().also(system::getMemoryInfo).availMem
    val before = available()
    when (clean(context, emptySet(), WAITS)) {
        null -> "A Ponte não conseguiu liberar."
        false -> "Não liberou: o serviço de velocidade do Valhalla está desligado."
        true -> {
            delay(SETTLE_MS)
            freedText(available() - before)
        }
    }
}

/**
 * The same before a heavy game opens, only when memory is short: with 8 GB
 * available it gave nothing back and held the game for 2 to 3 s (Odin, 28/12/2026).
 * Gives up soon: it never keeps the game from opening. [keep]: apps not to end.
 */
suspend fun makeRoom(context: Context, keep: Set<String>) {
    withContext(Dispatchers.IO) {
        val now = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(now)
        val short = isShort(now.availMem)
        debugNote { "memória: ${now.availMem / 1_048_576} MB, ${if (short) "limpa" else "não limpa"}" }
        if (short) clean(context, keep, ROOM_WAITS)
    }
}

/** What the video driver kept from the last game does not count as available, so that still leads to a cleaning. */
internal fun isShort(available: Long): Boolean = available < ROOM_BYTES

/** True when teto.sh finished, false when it did not answer in time, null when it could not be asked. */
private suspend fun clean(context: Context, keep: Set<String>, waits: Int): Boolean? {
    if (!DONE.parentFile!!.isDirectory) return false // teto.sh is not running
    val id = System.currentTimeMillis().toString()
    try {
        val list = (listOf(id) + idleApps(context).filter { it !in keep }).joinToString(" ")
        context.contentResolver.call(PONTE, "free", null, Bundle().apply { putString("apps", list) })
    } catch (e: RuntimeException) { // an older Ponte, or it died
        return null
    }
    repeat(waits) {
        delay(WAIT_MS)
        if (runCatching { DONE.readText().trim() }.getOrNull() == id) return true
    }
    return false
}

/**
 * Tells teto.sh what the game in front needs: its [cpu] plan, and sound without the equalizer.
 * With it on, sound arrives 46 to 90 ms later (Odin, 28/12/2026). False when the Ponte is too old to know the plan.
 */
suspend fun askForGame(context: Context, cpu: CpuPlan, directSound: Boolean): Boolean = withContext(Dispatchers.IO) {
    val asked = Bundle().apply {
        putInt("cpu", cpu.code)
        putBoolean("on", cpu == CpuPlan.BOOST) // all that Ponte 1.4 reads
        putBoolean("direct", directSound)
    }
    runCatching { context.contentResolver.call(PONTE, "boost", null, asked) }.getOrNull()?.getInt("cpu", -1) == cpu.code
}

internal fun idleApps(context: Context): List<String> = InstalledAppsRepository(context).otherPackages()
    .filter { it !in InstalledAppsRepository.PLAYERS && !HeavyGames.isPort(it) }

/** Small changes happen by themselves all the time: they are not a result. */
internal fun freedText(bytes: Long): String {
    val mb = (bytes / 1_048_576.0).roundToInt()
    return if (mb < 30) "A memória já estava livre." else "Liberou $mb MB."
}

private val PONTE = Uri.parse("content://org.valhallaos.ponte")
private val DONE = File("/dev/valhalla/liberou")
/** The heaviest measured, BOTW, takes 4.6 GB; the rest is slack. */
private const val ROOM_BYTES = 6L * 1024 * 1024 * 1024
private const val WAITS = 40
private const val ROOM_WAITS = 20
private const val WAIT_MS = 250L
private const val SETTLE_MS = 1_000L
