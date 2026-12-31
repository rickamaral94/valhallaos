package org.valhallaos.launcher.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/**
 * For a Switch game sold only by download, GameTDB draws a red card with the
 * eShop's name around a small picture. Red on every side and next to a real
 * box, it looks like a mistake: another region's box is used when there is
 * one, and otherwise only the picture.
 */
object ShopCover {
    private const val GRID = 40
    private const val LEAST = GRID * GRID / 2 // three quarters of the card is this red; no box comes near

    fun isOne(width: Int, height: Int, at: (Int, Int) -> Int): Boolean {
        if (height <= width) return false
        var red = 0
        for (y in 0 until GRID) for (x in 0 until GRID) {
            val color = at((x * width + width / 2) / GRID, (y * height + height / 2) / GRID)
            if (color shr 16 and 255 in 150..225 && color shr 8 and 255 < 25 && color and 255 < 45) red++
        }
        return red > LEAST
    }

    fun isOne(bytes: ByteArray): Boolean {
        val small = BitmapFactory.Options().apply { inSampleSize = 4 }
        val card = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, small) ?: return false
        return isOne(card.width, card.height, card::getPixel).also { card.recycle() }
    }

    /** The picture in the middle of the card; its place never changes. */
    fun art(bytes: ByteArray): ByteArray {
        val card = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val left = card.width * 37 / 352
        val top = card.height * 172 / 570
        val picture = Bitmap.createBitmap(card, left, top, card.width * 315 / 352 - left, card.height * 326 / 570 - top)
        return ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }
}
