package org.valhallaos.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Date
import java.util.Locale
import org.valhallaos.launcher.ui.theme.ValhallaColors

/** Real battery and clock, updated by the system's own broadcasts. */
@Composable
internal fun DeviceStatus() = DeviceStatus { level, charging, now ->
    if (level != null) {
        Text("$level%", color = ValhallaColors.OnSurface, fontSize = 13.sp, modifier = Modifier.padding(start = 18.dp, end = 6.dp))
        BatteryIcon(level, charging)
    }
    Text(
        DateFormat.getTimeFormat(LocalContext.current).format(now),
        color = ValhallaColors.OnSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 18.dp),
    )
}

/** The same, large, for the lock screen. */
@Composable
internal fun LockClock() = DeviceStatus { level, charging, now ->
    val context = LocalContext.current
    Text(
        DateFormat.getTimeFormat(context).format(now),
        color = Color.White, fontSize = 92.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold,
    )
    Text(
        DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), now).toString()
            .replaceFirstChar { it.uppercase() },
        color = ValhallaColors.OnSurface, fontSize = 20.sp, lineHeight = 26.sp,
    )
    if (level != null) {
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BatteryIcon(level, charging)
            Text("$level%" + if (charging) " · carregando" else "", color = ValhallaColors.Muted, fontSize = 15.sp)
        }
    }
}

@Composable
private fun DeviceStatus(content: @Composable (level: Int?, charging: Boolean, now: Date) -> Unit) {
    val context = LocalContext.current
    var battery by remember { mutableStateOf<Int?>(null) }
    var charging by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(Date()) }
    DisposableEffect(context) {
        fun tick() {
            now = Date()
        }
        fun read(intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            battery = if (level < 0) null else level * 100 / scale
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                tick()
                if (intent.action == Intent.ACTION_BATTERY_CHANGED) read(intent)
            }
        }
        tick()
        // The last known level, now: the first broadcast can take minutes.
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::read)
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    content(battery, charging, now)
}

@Composable
private fun BatteryIcon(level: Int, charging: Boolean) {
    val color = when {
        charging -> ValhallaColors.PlayBright
        level <= 15 -> ValhallaColors.Warning
        else -> ValhallaColors.OnSurface
    }
    Canvas(Modifier.size(25.dp, 12.dp)) {
        val body = Size(size.width - 3.dp.toPx(), size.height)
        val line = 1.5.dp.toPx()
        val inset = 3.dp.toPx()
        drawRoundRect(color, Offset(line / 2, line / 2), Size(body.width - line, body.height - line), CornerRadius(3.dp.toPx()), Stroke(line))
        drawRoundRect(
            color, Offset(inset, inset),
            Size((body.width - 2 * inset) * level / 100f, body.height - 2 * inset), CornerRadius(1.dp.toPx()),
        )
        drawRoundRect(color, Offset(body.width + 1.dp.toPx(), size.height * 0.3f), Size(2.dp.toPx(), size.height * 0.4f), CornerRadius(1.dp.toPx()))
    }
}
