package org.valhallaos.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import org.valhallaos.launcher.model.LibraryItem

/**
 * Read-only view of launchable apps, via the narrow <queries> visibility in
 * the manifest (no QUERY_ALL_PACKAGES).
 */
class InstalledAppsRepository(private val context: Context) {

    private val packageManager = context.packageManager

    @Suppress("DEPRECATION") // FLAG_IS_GAME: still the only mark in older games
    fun launchableApps(): List<LibraryItem> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                val app = it.activityInfo.applicationInfo
                LibraryItem(
                    id = "app:${app.packageName}",
                    title = it.loadLabel(packageManager).toString(),
                    // Emulators call themselves games; the user can still move them.
                    isGame = app.packageName !in PLAYERS && (
                        app.category == ApplicationInfo.CATEGORY_GAME ||
                            app.flags and ApplicationInfo.FLAG_IS_GAME != 0 ||
                            app.packageName in KnownPresets.byPackage
                        ),
                    packageName = app.packageName,
                )
            }
    }

    companion object {
        /** Apps that run or stream games but are not one. */
        internal val PLAYERS: Set<String> =
            RomSystems.all.flatMap { it.emulators }.flatMap { it.components }.map { it.substringBefore('/') }.toSet() + setOf(
                "com.armsx2", "com.nanodata.armsx", "com.github.stenzek.duckstation", "info.cemu.cemu",
                "dev.eden.eden_emulator.nightly", "org.ppsspp.ppsspp", "org.ppsspp.ppssppgold",
                "com.xiaoji.egggame", "com.limelight", "psplay.grill.com", "com.scee.psxandroid",
            )
    }
}
