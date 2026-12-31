package org.valhallaos.launcher.console

import android.content.ContentResolver
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.WindowManager
import androidx.annotation.RequiresApi

/**
 * A console has one way up. Android's own lock keeps the screen still, but an app
 * may still ask for another side (ARMSX2 follows the sensor), so a window nobody
 * sees, above them all, asks for landscape and is the one obeyed. It is gone with
 * this process, or where an app hides what is over it; the lock stays.
 */
@RequiresApi(30)
class AlwaysLandscape(private val app: Context) {
    internal var window: View? = null
        private set

    fun start() {
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return
        lock(app.contentResolver, sideOf(display))
        if (window == null && Settings.canDrawOverlays(app)) window = attach(display)
    }

    private fun attach(display: Display): View? {
        val there = app.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val place = WindowManager.LayoutParams(
            1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSPARENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            alpha = 0f // not drawn at all: a game keeps the screen to itself
            screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            title = "AlwaysLandscape"
        }
        return try {
            View(there).also { there.getSystemService(WindowManager::class.java).addView(it, place) }
        } catch (e: RuntimeException) {
            Log.w("Valhalla", "landscape window", e)
            null
        }
    }

    internal companion object {
        /** The Portal's panel stands upright inside the case; AYN's Android kept it at 90 too. */
        fun side(width: Int, height: Int, rotation: Int): Int {
            val turned = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
            return if (width > height != turned) Surface.ROTATION_0 else Surface.ROTATION_90
        }

        @Suppress("DEPRECATION")
        private fun sideOf(display: Display) = Point().let { display.getRealSize(it); side(it.x, it.y, display.rotation) }

        fun lock(resolver: ContentResolver, side: Int) {
            try {
                // The side first: turning the sensor off shows it at once.
                put(resolver, Settings.System.USER_ROTATION, side)
                put(resolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            } catch (e: SecurityException) {
                Log.w("Valhalla", "Android keeps turning the screen", e)
            }
        }

        private fun put(resolver: ContentResolver, key: String, value: Int) {
            if (Settings.System.getInt(resolver, key, -1) != value) Settings.System.putInt(resolver, key, value)
        }
    }
}
