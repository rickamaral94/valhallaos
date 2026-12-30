package org.valhallaos.launcher

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.valhallaos.launcher.game.Battery
import org.valhallaos.launcher.game.GameModes
import org.valhallaos.launcher.game.GamePanel
import org.valhallaos.launcher.game.GameReading
import org.valhallaos.launcher.game.Ram
import org.valhallaos.launcher.model.HudMode
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.supervisor.Meters
import org.valhallaos.launcher.supervisor.SupervisorState
import org.valhallaos.launcher.ui.ModeButton
import org.valhallaos.launcher.ui.PanelBody
import org.valhallaos.launcher.ui.Sample
import org.valhallaos.launcher.ui.theme.ValhallaLauncherTheme
import java.io.File

/** Both side menus are read at one glance: on the Portal's screen (468 dp high) nothing is left to slide to. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w832dp-h468dp-land-xhdpi")
class PanelFitTest {
    @get:Rule(order = 0)
    val device = FakeDevice()

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<MainActivity>()

    private fun fits(name: String, wide: Int, panel: @Composable () -> Unit) {
        rule.runOnUiThread {
            rule.activity.setContent { ValhallaLauncherTheme { Box(Modifier.width(wide.dp).fillMaxHeight()) { panel() } } }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val picture = android.graphics.Bitmap.createBitmap(wide * 2, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File("build/gallery").mkdirs()
            File("build/gallery/$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            assertEquals(936, view.height)
        }
        val slide = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
        assertTrue("$name has ${slide / 2} dp left to slide to", slide == 0f)
    }

    @Test
    fun performancePanelFits() {
        val hot = SupervisorState(
            PowerChoice(PowerProfile.ULTRA, 120), verified = true, limited = true, cpuMhz = 3187, gpuMhz = 692,
            fanLevel = 3, temperatureC = 71, cpuNowMhz = 2400, gpuNowMhz = 615,
        )
        val sample = Sample(6L shl 30, 12L shl 30, 76, 330, 120, hot)
        fits("30-painel-cabe", 330) {
            PanelBody(sample, false, { ModeButton(PowerProfile.ULTRA, PowerProfile.entries, false, it) {} }) {}
        }
    }

    @Test
    fun gamePanelFitsWithEverythingShown() {
        val reading = GameReading(
            Meters(fps = 59.9, cpuMhz = 2400, gpuMhz = 680, gpuBusy = 92, cpuC = 78, gpuC = 74),
            Battery(76, 36.0, 12.4, 4.2), Ram(8L shl 30, 12L shl 30), "processador e GPU",
        )
        fits("31-jogo-cabe", 320) {
            GamePanel({ reading }, HudMode.SIMPLE, {}, {}, { "" }, GameModes({ PowerProfile.PERFORMANCE }) { "" }) {}
        }
    }
}
