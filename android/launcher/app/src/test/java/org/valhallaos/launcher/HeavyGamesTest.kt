package org.valhallaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.valhallaos.launcher.data.HeavyGames
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

class HeavyGamesTest {
    private fun rom(system: String) = LibraryItem("r", "Jogo", true, system = system)
    private fun app(name: String) = LibraryItem("a", "App", false, packageName = name)

    @Test fun `heavy games open in Ultra at the console's own rate`() {
        val ultra = PowerChoice(PowerProfile.ULTRA, 60)
        listOf(
            rom("switch"), rom("wiiu"), app("dev.nxnative.android.peanuts"), app("dev.nxnative.android.evolved"),
            app("com.botwrecomp.android"), app("com.totkrecompandroid"),
        ).forEach { assertEquals(it.toString(), ultra, HeavyGames.modeFor(it, 60)) }
        assertEquals(120, HeavyGames.modeFor(rom("switch"), null)!!.refreshHz)
    }

    @Test fun `light games and apps follow the console`() =
        listOf(rom("snes"), rom("ps2"), app("com.android.chrome"), app("com.tailscale.ipn")).forEach { assertNull(HeavyGames.modeFor(it, 60)) }
}
