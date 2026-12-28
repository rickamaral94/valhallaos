package org.valhallaos.launcher.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.io.IOException
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.ui.theme.ValhallaColors

internal fun boundedSize(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Pair<Int, Int> {
    val scale = minOf(1.0, maxWidth.toDouble() / width, maxHeight.toDouble() / height)
    return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
}

/** Two colours of one item: [main] lights the screen around it. */
class Tint(val main: Color, val deep: Color)

/** A picture, plus the tiny blurred copy that stands for it as background light. */
class Artwork(val picture: ImageBitmap, val light: ImageBitmap, val tint: Tint)

/** Decodes pictures at card size; keeps at most 24 MB in memory. */
internal object ArtLoader {
    // Budgets are in KiB. Android may keep the Home activity alive for the entire game.
    private const val FOREGROUND = 24 * 1024
    private const val WIDE = 6 * 1024
    private const val HIDDEN = 4 * 1024
    private var epoch = 0L
    private var visible = true

    @Synchronized
    fun foreground(lowMemory: Boolean) {
        visible = true
        if (lowMemory) pressure() else {
            memory.resize(FOREGROUND)
            landscapes.resize(WIDE)
        }
    }

    @Synchronized
    fun background() {
        visible = false
        epoch++
        memory.resize(HIDDEN)
        landscapes.evictAll()
    }

    @Synchronized
    fun pressure() {
        epoch++
        memory.evictAll()
        landscapes.evictAll()
        memory.resize(HIDDEN)
        landscapes.resize(1)
    }

    // A decode already running on an IO thread must not refill an evicted cache.
    @Synchronized
    internal fun ticket() = epoch

    @Synchronized
    internal fun keep(key: String, image: Artwork, started: Long) {
        if (visible && started == epoch) memory.put(key, image)
    }

    @Synchronized
    internal fun keepWide(key: String, image: ImageBitmap, started: Long) {
        if (visible && started == epoch) landscapes.put(key, image)
    }

    internal fun retainedKiB() = memory.size() + landscapes.size()

    private val landscapes = object : LruCache<String, ImageBitmap>(WIDE) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4 / 1024 + 1
    }

    fun panorama(context: Context, uri: String): ImageBitmap? {
        val started = ticket()
        return landscapes.get(uri) ?: decode(context, Uri.parse(uri), 1280, 720)?.asImageBitmap()?.also {
            keepWide(uri, it, started)
        }
    }

    private const val MAX_WIDTH_PX = 420
    private const val ICON_PX = 192

    private val memory = object : LruCache<String, Artwork>(FOREGROUND) {
        override fun sizeOf(key: String, value: Artwork) = (value.picture.width * value.picture.height + value.light.width * value.light.height) * 4 / 1024 + 1
    }

    private fun key(item: LibraryItem) = item.cover ?: item.id

    fun cached(item: LibraryItem): Artwork? = memory.get(key(item))

    fun load(context: Context, item: LibraryItem): Artwork? {
        val started = ticket()
        cached(item)?.let { return it }
        val bitmap = item.cover?.let { decode(context, Uri.parse(it)) } ?: icon(context, item) ?: return null
        val light = lightOf(bitmap)
        return Artwork(bitmap.asImageBitmap(), light.asImageBitmap(), tintOf(light)).also { keep(key(item), it, started) }
    }

    private fun decode(context: Context, uri: Uri, maxWidth: Int = MAX_WIDTH_PX, maxHeight: Int = 640): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // its pixels are read for the light
            val (w, h) = boundedSize(info.size.width, info.size.height, maxWidth, maxHeight)
            decoder.setTargetSize(w, h)
        }
    } catch (e: IOException) {
        null // missing or damaged picture
    } catch (e: SecurityException) {
        null
    }

    private fun icon(context: Context, item: LibraryItem): Bitmap? = try {
        item.packageName?.let { context.packageManager.getApplicationIcon(it).toBitmap(ICON_PX, ICON_PX) }
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }
}

/**
 * Blur without a blur: 32 px averaged a few times, later stretched over the
 * screen by the GPU like any other picture. Costs nothing per frame.
 */
private fun lightOf(source: Bitmap): Bitmap {
    val side = LIGHT_PX
    var small = source
    while (small.width > side * 2 && small.height > side * 2) {
        small = Bitmap.createScaledBitmap(small, small.width / 2, small.height / 2, true)
    }
    small = Bitmap.createScaledBitmap(small, side, side, true)
    var pixels = IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
    repeat(3) {
        val out = IntArray(pixels.size)
        for (y in 0 until side) for (x in 0 until side) {
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (dy in -2..2) for (dx in -2..2) {
                val p = pixels[(y + dy).coerceIn(0, side - 1) * side + (x + dx).coerceIn(0, side - 1)]
                val alpha = p ushr 24
                a += alpha
                r += (p shr 16 and 0xFF) * alpha
                g += (p shr 8 and 0xFF) * alpha
                b += (p and 0xFF) * alpha
            }
            if (a > 0) out[y * side + x] = (0xFF shl 24) or (r / a shl 16) or (g / a shl 8) or (b / a)
        }
        pixels = out
    }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
}

private const val LIGHT_PX = 32

/** Average colour, weighted towards the vivid pixels. */
private fun tintOf(light: Bitmap): Tint {
    val hsv = FloatArray(3)
    var r = 0f
    var g = 0f
    var b = 0f
    var total = 0f
    for (y in 0 until light.height) for (x in 0 until light.width) {
        val p = light.getPixel(x, y)
        android.graphics.Color.colorToHSV(p, hsv)
        val weight = 0.05f + hsv[1] * hsv[2]
        r += android.graphics.Color.red(p) * weight
        g += android.graphics.Color.green(p) * weight
        b += android.graphics.Color.blue(p) * weight
        total += weight
    }
    android.graphics.Color.RGBToHSV((r / total).toInt(), (g / total).toInt(), (b / total).toInt(), hsv)
    val saturation = hsv[1].coerceAtMost(0.8f)
    return Tint(Color.hsv(hsv[0], saturation, max(hsv[2], 0.7f)), Color.hsv(hsv[0], saturation, 0.25f))
}

/** Pairs that look good on OLED black; an item without picture gets one of them. */
private val PALETTE = listOf(
    0xFF7B5CFF to 0xFF1B0F52, 0xFFFF5C7A to 0xFF4A0D2B, 0xFF18C5B5 to 0xFF06323F, 0xFFFF9145 to 0xFF55170F,
    0xFF4C8DFF to 0xFF0C1C57, 0xFFE85CD0 to 0xFF3A0D58, 0xFF8BD450 to 0xFF0E3B2C, 0xFFFFC145 to 0xFF5A2408,
).map { (main, deep) -> Tint(Color(main), Color(deep)) }

/** Title hash with its bits spread: similar titles still differ. */
private fun seedOf(item: LibraryItem): Int = (item.title.hashCode() * -0x61c88647).let { it xor (it ushr 15) }

private fun paletteOf(item: LibraryItem) = PALETTE[(seedOf(item) ushr 8).mod(PALETTE.size)]

@Composable
fun rememberArtwork(item: LibraryItem): Artwork? {
    val context = LocalContext.current
    // Keyed on the item: a reused card must not show the previous picture.
    return key(item.id, item.cover) {
        val art by produceState(ArtLoader.cached(item)) {
            if (value == null) value = withContext(Dispatchers.IO) { ArtLoader.load(context, item) }
        }
        art
    }
}

@Composable
fun rememberPanorama(uri: String?): ImageBitmap? {
    if (uri == null) return null
    val context = LocalContext.current
    return key(uri) {
        val picture by produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) { ArtLoader.panorama(context, uri) }
        }
        picture
    }
}

/** For an LED: full light, and vivid, or it looks white. Greys do become white. */
internal fun ledOf(color: Color): Int = vivid(color, 0.9f, 1f)

/** The same colour, light enough to read as a thin line on navy. */
internal fun accentOf(rgb: Int): Color = Color(vivid(Color(rgb), 0f, 0.55f))

private fun vivid(color: Color, least: Float, most: Float): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[1] = if (hsv[1] < 0.12f) 0f else hsv[1].coerceIn(least, most)
    hsv[2] = 1f
    return android.graphics.Color.HSVToColor(hsv)
}

fun tintFor(item: LibraryItem, art: Artwork?): Tint = art?.tint ?: paletteOf(item)

/** The person's picture; else the app's icon over its own light; else drawn art. */
@Composable
fun Cover(item: LibraryItem, art: Artwork?, modifier: Modifier = Modifier, showTitle: Boolean = true) {
    Box(modifier.background(Color(0xFF12151D)), contentAlignment = Alignment.Center) {
        when {
            art != null && item.cover != null && art.picture.width <= art.picture.height * 0.9f ->
                Image(art.picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            // Square and wide boxes (PlayStation, Super Nintendo) are shown whole.
            art != null -> {
                Image(
                    art.light, null, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop, alpha = 0.55f, filterQuality = FilterQuality.Low,
                )
                Image(
                    art.picture, null, Modifier.fillMaxSize(if (item.cover != null) 1f else 0.5f),
                    contentScale = ContentScale.Fit,
                )
            }
            else -> {
                DrawnArt(item, Modifier.fillMaxSize())
                if (showTitle) {
                    Text(
                        item.title,
                        color = Color.White,
                        fontSize = 17.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                    )
                }
            }
        }
        // A thin light on top, as if the card had an edge.
        Box(Modifier.fillMaxSize().background(EDGE))
    }
}

private val EDGE = Brush.verticalGradient(0f to Color(0x24FFFFFF), 0.12f to Color.Transparent)

/** Original, abstract art; the title picks drawing and colours, always the same ones. */
@Composable
private fun DrawnArt(item: LibraryItem, modifier: Modifier) {
    val tint = paletteOf(item)
    val seed = seedOf(item)
    Box(
        modifier.clipToBounds().drawWithCache {
            val base = Brush.linearGradient(listOf(tint.main, tint.deep), Offset(size.width, 0f), Offset(0f, size.height))
            val shade = Brush.verticalGradient(0.25f to Color.Transparent, 0.75f to Color(0xA6000000), 1f to Color(0xE6000000))
            onDrawBehind {
                drawRect(base)
                when (seed.mod(6)) {
                    0 -> rings(seed)
                    1 -> sun()
                    2 -> beams()
                    3 -> diamonds(seed)
                    4 -> horizon()
                    else -> hills(seed, tint.deep)
                }
                drawRect(shade)
            }
        },
    )
}

private fun DrawScope.rings(seed: Int) {
    val center = Offset(size.width * if (seed.mod(8) < 4) 0.85f else 0.3f, size.height * 0.3f)
    for (i in 1..5) {
        drawCircle(Color.White.copy(alpha = 0.22f - i * 0.03f), size.width * 0.17f * i, center, style = Stroke(size.width * 0.05f))
    }
}

private fun DrawScope.sun() {
    val radius = size.width * 0.34f
    val center = Offset(size.width / 2, size.height * 0.36f)
    drawCircle(Color.White.copy(alpha = 0.12f), radius * 1.35f, center)
    val disc = Path().apply {
        addOval(Rect(center, radius))
        for (i in 0..3) {
            val top = center.y + radius * (0.1f + i * 0.24f)
            op(this, Path().apply {
                addRect(Rect(0f, top, size.width, top + radius * (0.05f + i * 0.025f)))
            }, PathOperation.Difference)
        }
    }
    drawPath(disc, Brush.verticalGradient(listOf(Color(0xF2FFFFFF), Color(0x40FFFFFF)), center.y - radius, center.y + radius))
}

private fun DrawScope.diamonds(seed: Int) {
    val center = Offset(size.width * (0.35f + (seed ushr 4).mod(4) * 0.1f), size.height * 0.33f)
    for (i in 4 downTo 1) {
        val r = size.width * 0.15f * i
        val path = Path().apply {
            moveTo(center.x, center.y - r * 1.3f)
            lineTo(center.x + r, center.y)
            lineTo(center.x, center.y + r * 1.3f)
            lineTo(center.x - r, center.y)
            close()
        }
        drawPath(path, Color.White.copy(alpha = 0.07f + 0.1f * (4 - i) / 3f))
    }
}

/** A floor of light running to a vanishing point. */
private fun DrawScope.horizon() {
    val y = size.height * 0.42f
    val line = size.width * 0.012f
    drawCircle(Color.White.copy(alpha = 0.8f), size.width * 0.16f, Offset(size.width * 0.5f, y - size.width * 0.2f))
    for (i in -6..6) {
        drawLine(
            Color.White.copy(alpha = 0.35f), Offset(size.width * (0.5f + i * 0.06f), y),
            Offset(size.width * (0.5f + i * 0.4f), size.height), line,
        )
    }
    for (i in 0..5) {
        val row = y + (size.height - y) * (i / 5f) * (i / 5f)
        drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, row), Offset(size.width, row), line)
    }
}

private fun DrawScope.beams() = rotate(-32f) {
    val step = size.width * 0.24f
    for (i in -2..6) {
        drawRoundRect(
            Color.White.copy(alpha = 0.05f + (i + 2) % 3 * 0.06f),
            Offset(i * step, -size.height * 0.3f + (i + 2) % 4 * size.height * 0.12f),
            Size(step * 0.62f, size.height * 0.95f), CornerRadius(step),
        )
    }
}

private fun DrawScope.hills(seed: Int, deep: Color) {
    drawCircle(Color.White.copy(alpha = 0.75f), size.width * 0.11f, Offset(size.width * 0.72f, size.height * 0.2f))
    for (layer in 0..2) {
        val path = Path().apply {
            moveTo(0f, size.height)
            for (step in 0..24) {
                val x = step / 24f
                val wave = sin(x * (4f + layer) + seed.mod(7) + layer * 2f) * 0.07f
                lineTo(x * size.width, size.height * (0.38f + layer * 0.14f + wave))
            }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, deep.copy(alpha = 0.45f + layer * 0.2f))
    }
}

/** Stretches the item's light over [modifier]; its palette when it has none. */
@Composable
fun ArtLight(item: LibraryItem, art: Artwork?, modifier: Modifier, alpha: Float) {
    if (art != null) {
        Image(art.light, null, modifier, contentScale = ContentScale.FillBounds, alpha = alpha, filterQuality = FilterQuality.Low)
    } else {
        val tint = paletteOf(item)
        Box(
            modifier.background(
                Brush.linearGradient(
                    listOf(tint.main.copy(alpha = alpha), tint.deep.copy(alpha = alpha)),
                    Offset(Float.POSITIVE_INFINITY, 0f), Offset(0f, Float.POSITIVE_INFINITY),
                ),
            ),
        )
    }
}

internal val SCRIM = ValhallaColors.Background
