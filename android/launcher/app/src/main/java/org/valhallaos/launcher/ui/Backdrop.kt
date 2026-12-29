package org.valhallaos.launcher.ui

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Valhalla's scene as Android's wallpaper. Android still draws its own list of
 * open apps, and the wallpaper is what shows behind it.
 * Turning it off brings back Android's own: an app may not read the one of before.
 */
class Backdrop(private val context: Context) {
    private val manager = WallpaperManager.getInstance(context)
    private val prefs = context.getSharedPreferences("backdrop", Context.MODE_PRIVATE)

    val available get() = manager.isWallpaperSupported && manager.isSetWallpaperAllowed
    val on get() = prefs.getBoolean("on", false)

    /** False: Android refused, and nothing changed. */
    suspend fun toggle(): Boolean = withContext(Dispatchers.IO) {
        val next = !on
        try {
            if (next) {
                val screen = context.resources.displayMetrics
                manager.setBitmap(backdropImage(maxOf(screen.widthPixels, screen.heightPixels), minOf(screen.widthPixels, screen.heightPixels)))
            } else {
                manager.clear()
            }
            prefs.edit { putBoolean("on", next) }
            true
        } catch (e: IOException) {
            false
        }
    }
}

/** The lock screen's scene, darker, so that the open apps stand out. */
internal fun backdropImage(width: Int, height: Int): Bitmap {
    val image = ImageBitmap(width, height)
    val size = Size(width.toFloat(), height.toFloat())
    val scene = fjordScene(size, Color(0xFF4EDAC6))
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), size) {
        scene()
        drawRect(Color(0x73040A16))
    }
    return image.asAndroidBitmap()
}
