package org.valhallaos.launcher

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.valhallaos.launcher.data.ShopCover
import java.io.ByteArrayOutputStream

/** The card as GameTDB draws it: 352 x 570, the picture from 35,170 to 316,327. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShopCoverTest {
    private fun jpeg(back: Int, inside: Int): ByteArray {
        val card = Bitmap.createBitmap(352, 570, Bitmap.Config.ARGB_8888)
        Canvas(card).run {
            drawColor(back)
            drawRect(35f, 170f, 317f, 328f, Paint().apply { color = inside })
        }
        return ByteArrayOutputStream().also { card.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }

    @Test
    fun theCardIsKnownAndABoxIsNot() {
        assertTrue(ShopCover.isOne(jpeg(Color.rgb(192, 0, 15), Color.GREEN)))
        assertFalse(ShopCover.isOne(jpeg(Color.rgb(40, 60, 90), Color.rgb(192, 0, 15))))
        assertFalse("não é uma imagem", ShopCover.isOne(ByteArray(20)))
    }

    @Test
    fun onlyThePictureIsLeft() {
        val bytes = ShopCover.art(jpeg(Color.rgb(192, 0, 15), Color.GREEN))
        val art = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        assertTrue(art.width > art.height)
        for ((x, y) in listOf(0 to 0, art.width - 1 to 0, 0 to art.height - 1, art.width - 1 to art.height - 1)) {
            val color = art.getPixel(x, y)
            assertTrue("vermelho em $x,$y", Color.green(color) > 200 && Color.red(color) < 60)
        }
        assertFalse(ShopCover.isOne(bytes))
        assertEquals(278, art.width)
    }
}
