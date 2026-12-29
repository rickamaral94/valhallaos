package org.valhallaos.launcher

import android.media.AudioManager
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings
import org.valhallaos.launcher.console.VolumeOverlay
import java.util.concurrent.TimeUnit

/** That Android hands the keys over only a device tells. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w853dp-h480dp-land-360dpi")
class VolumeOverlayTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val volume = VolumeOverlay(app)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    @Before
    fun allowed() = ShadowSettings.setCanDrawOverlays(true)

    @Test
    fun followsTheKeysAndLeaves() {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max - 1, 0)
        repeat(2) { volume.key(AudioManager.ADJUST_RAISE) }
        assertEquals("the top shows too", 100, volume.bar!!.percent)
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        volume.key(AudioManager.ADJUST_LOWER)
        assertEquals(max - 1, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        assertNotNull("each press starts the time again", volume.bar)
        shadowOf(Looper.getMainLooper()).idleFor(2, TimeUnit.SECONDS)
        assertNull(volume.bar)
    }

    @Test
    fun withoutPermissionToShowTheKeysStillWork() {
        ShadowSettings.setCanDrawOverlays(false)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
        volume.key(AudioManager.ADJUST_SAME)
        volume.key(AudioManager.ADJUST_RAISE)
        assertEquals(4, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
        assertNull(volume.bar)
    }
}
