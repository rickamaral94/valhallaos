package org.valhallaos.launcher.console

import android.annotation.SuppressLint
import android.app.Application
import android.util.Log

/**
 * Android's status bar, notification shade and recent apps, out of the way
 * everywhere, games included. It holds while this process lives and comes back
 * by itself if it ends. Only on Valhalla OS: it takes STATUS_BAR, which no
 * installed app gets, and a call outside the public SDK (rom/package/sysconfig.xml).
 */
@SuppressLint("WrongConstant", "PrivateApi")
fun hideAndroidBars(app: Application) {
    try {
        val bars = app.getSystemService("statusbar") ?: return
        val type = Class.forName("android.app.StatusBarManager")
        type.getMethod("disable", Int::class.javaPrimitiveType).invoke(bars, EXPAND or ICONS or ALERTS or SYSTEM_INFO or CLOCK or RECENT)
        type.getMethod("disable2", Int::class.javaPrimitiveType).invoke(bars, QUICK_SETTINGS or SHADE)
    } catch (e: ReflectiveOperationException) {
        Log.w("Valhalla", "Android's bars stay", e)
    }
}

// StatusBarManager.DISABLE_* and DISABLE2_*
private const val EXPAND = 0x00010000
private const val ICONS = 0x00020000
private const val ALERTS = 0x00040000
private const val SYSTEM_INFO = 0x00100000
private const val CLOCK = 0x00800000
private const val RECENT = 0x01000000
private const val QUICK_SETTINGS = 1
private const val SHADE = 1 shl 2
