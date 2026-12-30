package org.valhallaos.launcher.lock

import android.app.Activity
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.ContextCompat
import org.valhallaos.launcher.MainActivity
import org.valhallaos.launcher.R

/**
 * Home while Android has not opened the user's storage yet, when no other home
 * can run. It stands where Android would write "Phone is starting", looks like
 * the last frame of the boot animation, and leaves as soon as the launcher can
 * take over. In the manifest it only outranks Android's own (-1000).
 *
 * It also covers Android's lock until [LockActivity] is there, or its wallpaper
 * would flash between the two. Never for long: the PIN must stay within reach.
 */
class BootScreen : Activity() {
    private var leaving = false
    private var shown = false
    private var covering = false
    private val giveUp = Runnable { uncover() }
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = leave()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(Mark(this))
        covering = LockScreen.enabled(this) && !SafeStart.on
        if (covering) {
            setShowWhenLocked(true)
            // Asked for from here, with our picture still on, it comes with no blank in between.
            window.decorView.post { if (waiting()) LockScreen.show(this) }
            window.decorView.postDelayed(giveUp, COVER_MS)
        }
        window.insetsController?.hide(WindowInsets.Type.systemBars())
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(giveUp)
        unregisterReceiver(unlocked)
        super.onDestroy()
    }

    /**
     * Android would look for the home by itself when this one ends, but slide it
     * in over an empty screen. Asked for from here it just appears, and this
     * screen stays behind it until it is drawn ([onStop]).
     */
    private fun leave() {
        // Started behind the lock screen, the launcher would jump in front of it for a moment.
        if (leaving || !shown || !LockScreen.unlockedOnce(this) || covering && waiting()) return
        leaving = true
        try {
            startActivity(
                Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
                ActivityOptions.makeCustomAnimation(this, 0, 0).toBundle(),
            )
        } catch (e: RuntimeException) {
            finish()
        }
    }

    private fun waiting() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    override fun onResume() {
        super.onResume()
        shown = true
        leave()
    }

    override fun onStop() {
        super.onStop()
        shown = false
        if (leaving) finish() else uncover()
    }

    private fun uncover() {
        if (!covering) return
        covering = false
        setShowWhenLocked(false)
        leave()
    }

    /** The first frame of the loop that rom/bootanimation draws, where it is there on a 1920x1080 screen. */
    private class Mark(context: Context) : View(context) {
        private val mark = BitmapFactory.decodeResource(resources, R.drawable.boot_mark)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.BLACK)
            val unit = minOf(width / 1920f, height / 1080f)
            val left = width / 2f - mark.width / 2f * unit
            val top = height / 2f - 380 * unit
            canvas.drawBitmap(mark, null, RectF(left, top, left + mark.width * unit, top + mark.height * unit), paint)
        }
    }

    private companion object {
        const val COVER_MS = 10_000L
    }
}
