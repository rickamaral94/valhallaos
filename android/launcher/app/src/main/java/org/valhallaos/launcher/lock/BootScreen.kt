package org.valhallaos.launcher.lock

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.ContextCompat

/**
 * Home while Android has not opened the user's storage yet, when no other home
 * can run. It stands where Android would write "Phone is starting", looks like
 * the last frame of the boot animation, and leaves as soon as the launcher can
 * take over. In the manifest it only outranks Android's own (-1000).
 */
class BootScreen : Activity() {
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = leave()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(Mark(this))
        window.insetsController?.hide(WindowInsets.Type.systemBars())
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_EXPORTED)
        // It may have happened between the choice of this screen and now.
        if (LockScreen.unlockedOnce(this)) leave()
    }

    override fun onDestroy() {
        unregisterReceiver(unlocked)
        super.onDestroy()
    }

    /** Android looks for the home again when this one ends, and finds the launcher. */
    private fun leave() {
        finish()
        overridePendingTransition(0, 0)
    }

    private class Mark(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val path = Path()

        // The size and place of rom/package/bootanimation.zip, drawn at 960x540.
        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.BLACK)
            val unit = minOf(width / 960f, height / 540f) * 9
            path.rewind()
            for (points in SHAPES) {
                for (i in points.indices step 2) {
                    val x = width / 2f + (points[i] - 12) * unit
                    val y = height * (230f / 540) + (points[i + 1] - 12) * unit
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            canvas.drawPath(path, paint)
        }
    }

    private companion object {
        val SHAPES = arrayOf(
            floatArrayOf(1f, 3f, 8f, 3f, 12.4f, 12.6f, 10f, 18f),
            floatArrayOf(14f, 3f, 23f, 3f, 12.6f, 21f, 11f, 21f, 9.8f, 18.4f, 16.4f, 7f),
        )
    }
}
