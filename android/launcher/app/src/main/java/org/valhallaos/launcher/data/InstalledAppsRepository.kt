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
                    isGame = app.category == ApplicationInfo.CATEGORY_GAME ||
                        app.flags and ApplicationInfo.FLAG_IS_GAME != 0 ||
                        app.packageName in KnownPresets.byPackage,
                    packageName = app.packageName,
                )
            }
    }
}
