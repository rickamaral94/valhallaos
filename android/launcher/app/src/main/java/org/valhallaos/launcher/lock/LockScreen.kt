package org.valhallaos.launcher.lock

import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.UserManager
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import org.valhallaos.launcher.MainActivity
import org.valhallaos.launcher.console.AlwaysLandscape
import org.valhallaos.launcher.console.Farewell
import org.valhallaos.launcher.console.PowerMenu
import org.valhallaos.launcher.console.Speakers
import org.valhallaos.launcher.console.VolumeOverlay
import org.valhallaos.launcher.console.hideAndroidBars
import org.valhallaos.launcher.console.wearOurColors
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.supervisor.ScreenLight
import org.valhallaos.launcher.ui.isConsole

/**
 * Valhalla's own screen in front of Android's lock. It only covers the lock:
 * the PIN is still asked, checked and kept by Android, and this app never sees
 * it. Without a PIN, leaving this screen is all there is. If the launcher is not
 * running, Android's lock screen shows as always.
 *
 * It also runs before the first PIN after a restart, when the app's normal
 * storage is still encrypted: only device-protected storage is read here.
 */
object LockScreen {
    private fun prefs(context: Context): SharedPreferences {
        val open = context.createDeviceProtectedStorageContext()
        if (unlockedOnce(context)) open.moveSharedPreferencesFrom(context, "lock") // where 0.14.0 kept it
        return open.getSharedPreferences("lock", Context.MODE_PRIVATE)
    }

    /** False from a restart until the first PIN. */
    fun unlockedOnce(context: Context) = context.getSystemService(UserManager::class.java)?.isUserUnlocked != false

    fun enabled(context: Context) = prefs(context).getBoolean("on", true)

    fun toggle(context: Context): Boolean = (!enabled(context)).also { on -> prefs(context).edit { putBoolean("on", on) } }

    /** Placed when the screen turns off, so it is what lights up first. */
    fun watch(app: Application) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = show(context)
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_EXPORTED)
    }

    fun show(context: Context) {
        if (!enabled(context)) return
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

/** The device has just started: nobody has typed the PIN yet, or there is none and Android waits for a swipe. */
class BootLock : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (SafeStart.on) return
        if (intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        val waiting = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        // BootScreen has usually asked for it already.
        if (!LockActivity.open && (waiting || !LockScreen.unlockedOnce(context))) LockScreen.show(context)
    }
}

/**
 * Android closes the launcher to update it and does not open it again. With the
 * screen off, unlocking then showed Android's empty recents (Odin, 31/12/2026).
 */
class Updated : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || SafeStart.on || !isConsole(context)) return
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        // A game on screen stays there.
        if (LockScreen.unlockedOnce(context) && Library.wasInFront(context)) {
            try {
                context.startActivity(
                    Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                )
            } catch (e: RuntimeException) {
                // The Home button still opens it.
            }
        }
        if (locked) LockScreen.show(context)
    }
}

class ValhallaApplication : Application() {
    /** Lives with the process, so that it also works behind a game. Null on somebody else's Android. */
    val screen by lazy { ScreenLight.of(this)?.also { it.watch(this) } }

    /** Null where the sound is not ours to touch. */
    var speakers: Speakers? = null
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        SafeStart.check(this)
    }

    override fun onCreate() {
        super.onCreate()
        if (SafeStart.on) return // Android keeps its bars, volume and buttons
        LockScreen.watch(this)
        if (isConsole(this)) {
            speakers = Speakers(this).also { it.start() }
            hideAndroidBars(this)
            wearOurColors(contentResolver)
            PowerMenu.takeButton(this)
            Farewell.watch(this)
            if (Build.VERSION.SDK_INT >= 30) AlwaysLandscape(this).start()
            if (Build.VERSION.SDK_INT >= 31) VolumeOverlay(this).start()
        }
    }
}
