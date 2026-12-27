package org.valhallaos.launcher.lock

import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.edit

/**
 * Valhalla's own screen in front of Android's lock. It only covers the lock:
 * the PIN is still asked, checked and kept by Android, and this app never sees
 * it. If the launcher is not running, Android's lock screen shows as always.
 */
object LockScreen {
    private fun prefs(context: Context) = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("on", true)

    fun toggle(context: Context): Boolean = (!enabled(context)).also { on -> prefs(context).edit { putBoolean("on", on) } }

    /** Placed when the screen turns off, so it is what lights up first. */
    fun watch(app: Application) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val keyguard = context.getSystemService(KeyguardManager::class.java) ?: return
                if (!enabled(context) || !keyguard.isDeviceSecure) return
                val screen = Intent(context, LockActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_USER_ACTION,
                )
                try {
                    context.startActivity(screen)
                } catch (e: RuntimeException) {
                    // Android's own lock screen is still there.
                }
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_EXPORTED)
    }
}

class ValhallaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LockScreen.watch(this)
    }
}
