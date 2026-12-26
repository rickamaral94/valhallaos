package org.valhallaos.launcher.data

import android.content.Context
import android.content.Intent
import org.valhallaos.launcher.model.InstalledApp

/**
 * Read-only view of launchable apps, via the narrow <queries> visibility in
 * the manifest (no QUERY_ALL_PACKAGES). Used to mark sample entries as
 * installed/missing and, later, to build the real "Todos os aplicativos".
 */
class InstalledAppsRepository(context: Context) {

    private val packageManager = context.applicationContext.packageManager

    fun launchableApps(): List<InstalledApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .map { resolveInfo ->
                InstalledApp(
                    label = resolveInfo.loadLabel(packageManager).toString(),
                    packageName = resolveInfo.activityInfo.packageName,
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun isInstalled(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        return packageManager.getLaunchIntentForPackage(packageName) != null
    }

    /**
     * Launch intent for [packageName], or null when not installed/launchable.
     * The caller decides how to report a missing app; never throws for that.
     */
    fun launchIntent(packageName: String?): Intent? {
        if (packageName.isNullOrBlank()) return null
        return packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
