package org.valhallaos.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.valhallaos.launcher.ui.Backdrop
import org.valhallaos.launcher.ui.backdropImage
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wallpaper get() = shadowOf(WallpaperManager.getInstance(context)).getBitmap(WallpaperManager.FLAG_SYSTEM)!!

    @Test
    fun `the scene fills the screen and stays dark enough for the open apps`() {
        val image = backdropImage(1920, 1080)
        File("build/gallery").mkdirs()
        File("build/gallery/fundo.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(1920 to 1080, image.width to image.height)
        val light = (0 until 1920 step 40).flatMap { x -> (0 until 1080 step 40).map { y -> Color.luminance(image.getPixel(x, y)) } }
        assertTrue("average ${light.average()}", light.average() in 0.005..0.2)
        assertEquals(255, Color.alpha(image.getPixel(0, 0)))
    }

    @Test
    fun `it is remembered and can be turned off`() = runBlocking {
        val backdrop = Backdrop(context)
        assertFalse(backdrop.on)
        assertTrue(backdrop.toggle())
        assertTrue(Backdrop(context).on)
        assertTrue(wallpaper.width > 4)
        assertTrue(backdrop.toggle())
        assertFalse(Backdrop(context).on)
    }
}
