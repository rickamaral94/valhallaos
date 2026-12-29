package org.valhallaos.launcher

import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.valhallaos.launcher.game.Battery
import org.valhallaos.launcher.game.GamePanelView
import org.valhallaos.launcher.game.GameReading
import org.valhallaos.launcher.game.TouchEditor
import org.valhallaos.launcher.game.hudText
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.FanCurves
import org.valhallaos.launcher.model.GameTuning
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.model.Spot
import org.valhallaos.launcher.supervisor.ConsoleTools
import org.valhallaos.launcher.supervisor.DeviceMeters
import org.valhallaos.launcher.supervisor.Meters
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class GameToolsTest {

    private val tuning = GameTuning(
        HudMode.FULL, setOf("a", "rb"), 16, mapOf("x" to Spot(5000, 7000)), Spot(1500, 7500), Spot(8000, 4000), CpuPlan.STEADY,
    )

    @Test
    fun `back closes the side menu once, only when let go, and never reaches the game`() {
        var closed = 0
        val menu = GamePanelView(
            ApplicationProvider.getApplicationContext(), read = { GameReading(null, null, null) }, hud = { HudMode.OFF }, nextHud = {},
            placeTouches = null, freeMemory = null, modes = null, close = { closed++ },
        )
        fun key(action: Int, code: Int, flags: Int = 0) = menu.view.dispatchKeyEvent(KeyEvent(0, 0, action, code, 0, 0, 0, 0, flags))
        assertTrue(key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertEquals(0, closed)
        assertTrue(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, KeyEvent.FLAG_CANCELED))
        assertEquals(0, closed)
        assertTrue(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        assertEquals(1, closed)
        assertFalse(key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(1, closed)
        menu.end()
    }

    @Test
    fun `a tuning survives being saved and damage is dropped`() {
        assertEquals(tuning, GameTuning.parse(tuning.save()))
        assertEquals(GameTuning(), GameTuning.parse("lixo"))
        assertEquals(false, GameTuning(cpu = CpuPlan.SAVER).isDefault)
        assertEquals(CpuPlan.BOOST, GameTuning.parse("""{"boost":true}""").cpu) // from before 0.22.0
        assertNull(GameTuning.parse("""{"cpu":"TURBO"}""").cpu)
        // Until 0.32.0 NORMAL only meant that nobody had chosen.
        assertNull(GameTuning.parse("""{"cpu":"NORMAL"}""").cpu)
        assertEquals(CpuPlan.SAVER, GameTuning.parse("""{"cpu":"SAVER"}""").cpu)
        assertEquals(CpuPlan.NORMAL, GameTuning.parse(GameTuning(cpu = CpuPlan.NORMAL).save()).cpu)
        assertEquals(listOf(0, 1, 2, 3, 4), CpuPlan.entries.map { it.code }) // the numbers teto.sh knows
        assertEquals(
            GameTuning(touch = mapOf("b" to Spot(1, 2))),
            GameTuning.parse("""{"hud":"HUGE","turbo":"a;reboot,start","hz":900,"touch":{"b":"1:2","q":"1:2","x":"1:99999","y":"1"}}"""),
        )
    }

    @Test
    fun `the plan is what the service expects`() {
        assertEquals(
            "rot=3 hz=16 turbo=a,rb touch=x@5000:7000 move=1500:7500:900 look=8000:4000:2000", tuning.plan(3),
        )
        assertNull(GameTuning(hud = HudMode.FULL).plan(0))
    }

    @Test
    fun `the panel never invents a number`() {
        val battery = Battery(80, 31.4, 6.25)
        assertEquals("Bat. 80%", hudText(HudMode.SIMPLE, null, battery))
        assertEquals("", hudText(HudMode.FULL, Meters(), null))
        assertEquals(
            "FPS 59.9   GPU 37% 615 MHz 61°   CPU 2726 MHz 58°   Vent. 3/8   Bat. 80% 31.4° 6.3 W",
            hudText(HudMode.FULL, Meters(59.9, 2726, 615, 37, 58, 61, 3), battery),
        )
        assertEquals("FPS 59.9   61°", hudText(HudMode.SIMPLE, Meters(fps = 59.9, cpuC = 58, gpuC = 61), null))
    }

    @Test
    fun `a hotter fan point is never slower`() {
        assertEquals(listOf(30, 30, 50, 75, 100), FanCurves.step(FanCurves.START, 0))
        assertEquals(listOf(0, 0, 0, 0, 0), FanCurves.step(FanCurves.START, 4))
        assertEquals(FanCurves.START, FanCurves.parse(FanCurves.save(FanCurves.START)))
        assertNull(FanCurves.parse("45:10"))
        assertNull(FanCurves.parse(""))
    }

    @Test
    fun `outside of the ROM nothing is asked and nothing is pretended`() = runBlocking {
        val asked = mutableListOf<String>()
        val off = ConsoleTools(available = false, power = { asked += it; "" }, input = { asked += it; "" })
        assertNull(off.meters())
        assertTrue(off.startInput("turbo=a")!!.contains("ROM"))
        assertTrue(asked.isEmpty())
        val on = ConsoleTools(
            available = true,
            power = { """{"ok":true,"fps":-1,"cpu_mhz":-1,"gpu_mhz":615}""" },
            input = { if (it == "stop") throw IOException() else """{"ok":false,"error":"motivo"}""" },
        )
        assertEquals(Meters(gpuMhz = 615), on.meters())
        assertEquals("motivo", on.startInput("turbo=a"))
        assertTrue(on.stopInput()!!.contains("não respondeu"))
    }

    @Test
    fun `without the service the kernel is read and gaps stay gaps`() {
        val sys = java.nio.file.Files.createTempDirectory("sys").toFile()
        fun put(path: String, text: String) = java.io.File(sys, path).apply { parentFile!!.mkdirs() }.writeText(text)
        assertNull(DeviceMeters(sys).read())
        put("class/drm/sde-crtc-0/measured_fps", "fps: 47.9 duration:1000000 frame_count:48\n")
        put("class/kgsl/kgsl-3d0/gpuclk", "680000000\n")
        put("class/kgsl/kgsl-3d0/gpu_busy_percentage", "99 %\n")
        put("class/thermal/thermal_zone1/type", "cpuss-0\n")
        put("class/thermal/thermal_zone1/temp", "77000\n")
        put("class/thermal/thermal_zone2/type", "cpu-1-3\n")
        put("class/thermal/thermal_zone2/temp", "84400\n")
        put("class/thermal/thermal_zone3/type", "battery\n")
        put("class/thermal/thermal_zone3/temp", "99000\n")
        assertEquals(Meters(fps = 47.9, gpuMhz = 680, gpuBusy = 99, cpuC = 84), DeviceMeters(sys).read())
    }

    @Test
    fun `touch a place, press a button`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var saved: GameTuning? = null
        val editor = TouchEditor(context, GameTuning(), onSave = { saved = it }, onCancel = {})
        editor.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        editor.layout(0, 0, 1920, 1080)
        fun touch(action: Int, x: Float, y: Float) = editor.onTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0))
        fun press(code: Int) = editor.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        press(KeyEvent.KEYCODE_BUTTON_A) // no place yet: ignored
        touch(MotionEvent.ACTION_DOWN, 960f, 540f)
        touch(MotionEvent.ACTION_UP, 960f, 540f)
        press(KeyEvent.KEYCODE_BUTTON_B)
        touch(MotionEvent.ACTION_DOWN, 962f, 541f) // on the marker: drags it
        touch(MotionEvent.ACTION_MOVE, 192f, 108f)
        touch(MotionEvent.ACTION_UP, 192f, 108f)
        press(KeyEvent.KEYCODE_BUTTON_X) // and now it belongs to X
        val bar = editor.getChildAt(0) as android.view.ViewGroup
        bar.getChildAt(0).performClick()
        assertEquals(GameTuning(touch = mapOf("x" to Spot(1000, 1000))), saved)
    }

    @Test
    fun memoryIsCleanedBeforeAGameOnlyWhenShort() {
        val gb = 1024L * 1024 * 1024
        assertTrue(org.valhallaos.launcher.game.isShort(4 * gb)) // the video driver still holds the last game
        assertFalse(org.valhallaos.launcher.game.isShort(8 * gb)) // the usual, back in the launcher
    }
}
