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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.ui.theme.ValhallaColors
import java.io.IOException

/** Decodes pictures at card size; keeps at most 24 MB in memory. */
private object CoverLoader {
    private const val MAX_WIDTH_PX = 360
    private const val ICON_PX = 192

    private val memory = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    private fun key(item: LibraryItem) = item.cover ?: item.id

    fun cached(item: LibraryItem): Bitmap? = memory.get(key(item))

    fun load(context: Context, item: LibraryItem): Bitmap? {
        cached(item)?.let { return it }
        val bitmap = when {
            item.cover != null -> decode(context, Uri.parse(item.cover)) ?: icon(context, item)
            else -> icon(context, item)
        }
        return bitmap?.also { memory.put(key(item), it) }
    }

    private fun decode(context: Context, uri: Uri): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val width = info.size.width
            if (width > MAX_WIDTH_PX) {
                decoder.setTargetSize(MAX_WIDTH_PX, (info.size.height * MAX_WIDTH_PX / width).coerceAtLeast(1))
            }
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

/** Cover, app icon, or a coloured card with the title, in that order. */
@Composable
fun Cover(item: LibraryItem, modifier: Modifier = Modifier, showTitle: Boolean = true) {
    val context = LocalContext.current
    val bitmap by produceState(CoverLoader.cached(item), item.id, item.cover) {
        if (value == null) value = withContext(Dispatchers.IO) { CoverLoader.load(context, item) }
    }
    val hue = ((item.system ?: item.id).hashCode() % 360 + 360) % 360f
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(Color.hsv(hue, 0.55f, 0.42f), Color.hsv(hue, 0.6f, 0.2f))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        val picture = bitmap
        when {
            picture != null && item.cover != null -> Image(
                picture.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            )
            picture != null -> Image(
                picture.asImageBitmap(), contentDescription = null,
                modifier = Modifier.fillMaxSize(0.62f), contentScale = ContentScale.Fit,
            )
            showTitle -> Text(
                item.title,
                color = ValhallaColors.OnSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp).padding(bottom = if (item.system != null) 16.dp else 0.dp),
            )
        }
        RomSystems.byId(item.system)?.let {
            Text(
                it.label,
                color = ValhallaColors.OnSurface,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color(0xB3000000))
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}
