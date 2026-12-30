package org.valhallaos.launcher.console

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * While Android turns off or restarts it shows the light leaving the V
 * (rom/overlay/framework). With little open it would be over before the light
 * is out. It asks the apps first and waits for their answer, up to ten seconds:
 * this one answers when the picture is dark. Other apps are asked meanwhile.
 */
object Farewell {
    /** The 2.2 s of the picture, and the moment that Android needs to open it. */
    const val HOLD_MS = 2_500L

    fun watch(app: Application) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // Only the system behind the apps starts again: nothing is on screen.
                if (intent.getBooleanExtra("android.intent.extra.SHUTDOWN_USERSPACE_ONLY", false)) return
                val answer = goAsync() ?: return
                Handler(Looper.getMainLooper()).postDelayed({ answer.finish() }, HOLD_MS)
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_SHUTDOWN), ContextCompat.RECEIVER_EXPORTED)
    }
}
