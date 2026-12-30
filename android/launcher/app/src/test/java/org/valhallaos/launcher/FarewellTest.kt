package org.valhallaos.launcher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.valhallaos.launcher.console.Farewell
import java.time.Duration

/** Android turns off only after the light in the V is out. */
@RunWith(RobolectricTestRunner::class)
class FarewellTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var answered = false

    private fun turnOff(intent: Intent) {
        answered = false
        val end = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { answered = true }
        }
        app.sendOrderedBroadcast(intent, null, end, Handler(Looper.getMainLooper()), 0, null, null)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `it holds for the picture and then lets go`() {
        Farewell.watch(app)
        turnOff(Intent(Intent.ACTION_SHUTDOWN))
        assertEquals(false, answered)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Farewell.HOLD_MS))
        assertEquals(true, answered)
        turnOff(Intent(Intent.ACTION_SHUTDOWN).putExtra("android.intent.extra.SHUTDOWN_USERSPACE_ONLY", true))
        assertEquals(true, answered)
    }
}
