package org.valhallaos.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ChangedPackages
import android.content.pm.LauncherApps
import android.content.pm.ResolveInfo
import android.os.Process
import android.os.SystemClock
import android.util.Log
import org.valhallaos.launcher.model.LibraryItem

/**
 * Read-only view of launchable apps, via the narrow <queries> visibility in
 * the manifest (no QUERY_ALL_PACKAGES).
 */
class InstalledAppsRepository(private val context: Context) {

    private val packageManager = context.packageManager

    private var sequence = 0

    /** What was installed, updated, removed or turned off since [seen]; null when nothing. Cheap: reads no app. */
    fun changes(): ChangedPackages? = packageManager.getChangedPackages(sequence)

    fun seen(changes: ChangedPackages?) {
        changes?.let { sequence = it.sequenceNumber }
    }

    fun launchableApps(): List<LibraryItem> {
        return entries().map {
            val app = it.activityInfo.applicationInfo
            LibraryItem(
                id = "app:${app.packageName}",
                title = TITLES[app.packageName] ?: it.loadLabel(packageManager).toString(),
                isGame = isGame(app),
                packageName = app.packageName,
            )
        }
    }

    /**
     * The games inside an app that holds several native ports (Peanuts, Cherry),
     * by the shortcuts it gives to the home screen. The app only offers the last
     * few played; pinning keeps the others. Empty when Valhalla is not the home.
     */
    fun gamesInside(packages: List<String>): List<LibraryItem> = try {
        val service = context.getSystemService(LauncherApps::class.java)
        if (packages.isEmpty() || !service.hasShortcutHostPermission()) emptyList() else packages.flatMap { name ->
            val query = LauncherApps.ShortcutQuery().setPackage(name)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
            val games = service.getShortcuts(query, Process.myUserHandle()).orEmpty()
                .filter { it.id.startsWith("game-") && it.isEnabled }.distinctBy { it.id }
            if (games.any { !it.isPinned }) service.pinShortcuts(name, games.map { it.id }, Process.myUserHandle())
            games.map {
                LibraryItem(
                    id = "app:$name#${it.id}", title = (it.longLabel ?: it.shortLabel ?: it.id).toString().trim(),
                    isGame = true, packageName = name, shortcut = it.id,
                )
            }
        }
    } catch (e: IllegalStateException) {
        emptyList() // the console is still locked
    } catch (e: SecurityException) {
        emptyList() // stopped being the home meanwhile
    }

    /** Packages that are not games, without reading each app's name (slow: it opens the app's file). */
    fun otherPackages(): List<String> =
        entries().map { it.activityInfo.applicationInfo }.filter { !isGame(it) }.map { it.packageName }

    private fun entries(): List<ResolveInfo> =
        packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }

    /** Emulators call themselves games; the user can still move them. */
    @Suppress("DEPRECATION") // FLAG_IS_GAME: still the only mark in older games
    private fun isGame(app: ApplicationInfo) = app.packageName !in PLAYERS && (
        app.category == ApplicationInfo.CATEGORY_GAME ||
            app.flags and ApplicationInfo.FLAG_IS_GAME != 0 ||
            app.packageName in KnownPresets.byPackage
        )

    companion object {
        /** Ports that call themselves by a working name. */
        private val TITLES = mapOf("com.gtavport.app" to "Grand Theft Auto V")

        /** Apps that run or stream games but are not one. */
        internal val PLAYERS: Set<String> =
            RomSystems.all.flatMap { it.emulators }.flatMap { it.components }.map { it.substringBefore('/') }.toSet() + setOf(
                "com.armsx2", "com.nanodata.armsx", "com.github.stenzek.duckstation", "info.cemu.cemu",
                "dev.eden.eden_emulator.nightly", "org.ppsspp.ppsspp", "org.ppsspp.ppssppgold",
                "com.xiaoji.egggame", "com.scee.psxandroid",
            ) + Streams.PACKAGES
    }
}

/**
 * Runs by itself: a port, a recompilation or an Android game. ROMs need an
 * emulator, and an emulator moved to the games is still one.
 */
val LibraryItem.isNative: Boolean
    get() = packageName != null && packageName !in InstalledAppsRepository.PLAYERS

/** For measuring on the console: written only after `setprop log.tag.Valhalla DEBUG`. */
internal inline fun debugNote(text: () -> String) {
    if (Log.isLoggable("Valhalla", Log.DEBUG)) Log.d("Valhalla", text())
}

/** Notes how long [work] took. */
internal inline fun <T> timed(what: String, work: () -> T): T {
    val start = SystemClock.elapsedRealtime()
    return work().also { debugNote { "$what: ${SystemClock.elapsedRealtime() - start} ms" } }
}
