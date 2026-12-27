package org.valhallaos.launcher.game

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.data.InstalledAppsRepository
import java.io.File
import kotlin.math.roundToInt

/**
 * Ends apps that are idle in the background. This Android ignores such a
 * request from any app, so the Ponte hands the list to stock/scripts/teto.sh,
 * whose "am kill" never touches what is on screen, playing sound or in use.
 * Games and emulators are left alone here: one may hold unsaved progress.
 * Returns what to tell the person, from the memory measured before and after.
 */
suspend fun freeMemory(context: Context): String = withContext(Dispatchers.IO) {
    val system = context.getSystemService(ActivityManager::class.java)
    fun available() = ActivityManager.MemoryInfo().also(system::getMemoryInfo).availMem
    val before = available()
    val id = System.currentTimeMillis().toString()
    try {
        val list = (listOf(id) + idleApps(context)).joinToString(" ")
        context.contentResolver.call(PONTE, "free", null, Bundle().apply { putString("apps", list) })
    } catch (e: RuntimeException) { // an older Ponte, or it died
        return@withContext "A Ponte não conseguiu liberar."
    }
    repeat(WAITS) {
        delay(WAIT_MS)
        if (runCatching { DONE.readText().trim() }.getOrNull() == id) {
            delay(SETTLE_MS)
            return@withContext freedText(available() - before)
        }
    }
    "Não liberou: o serviço de velocidade do Valhalla está desligado."
}

internal fun idleApps(context: Context): List<String> = InstalledAppsRepository(context).launchableApps()
    .filter { !it.isGame }.mapNotNull { it.packageName }.filter { it !in InstalledAppsRepository.PLAYERS }

/** Small changes happen by themselves all the time: they are not a result. */
internal fun freedText(bytes: Long): String {
    val mb = (bytes / 1_048_576.0).roundToInt()
    return if (mb < 30) "A memória já estava livre." else "Liberou $mb MB."
}

private val PONTE = Uri.parse("content://org.valhallaos.ponte")
private val DONE = File("/dev/valhalla/liberou")
private const val WAITS = 40
private const val WAIT_MS = 250L
private const val SETTLE_MS = 1_000L
