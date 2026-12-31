package org.valhallaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.valhallaos.launcher.data.HeavyGames
import org.valhallaos.launcher.data.RomSystems
import org.valhallaos.launcher.model.CpuPlan
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

class HeavyGamesTest {
    private fun rom(system: String) = LibraryItem("r", "Jogo", true, system = system)
    private fun app(name: String) = LibraryItem("a", "App", false, packageName = name)

    @Test fun `heavy games open in Ultra at 120 Hz whatever the console uses`() {
        val ultra = PowerChoice(PowerProfile.ULTRA, 120)
        listOf(
            rom("switch"), rom("wiiu"), app("dev.nxnative.android.peanuts"), app("dev.nxnative.android.evolved"),
            app("com.botwrecomp.android"), app("com.totkrecompandroid"),
        ).forEach { assertEquals(it.toString(), ultra, HeavyGames.modeFor(it)) }
    }

    @Test fun `PS3 is heavy and stops at Performance`() {
        assertEquals(PowerChoice(PowerProfile.PERFORMANCE, 120), HeavyGames.modeFor(rom("ps3")))
        assertEquals("ARMSX3", RomSystems.byId("ps3")?.emulators?.first()?.label)
    }

    @Test fun `each measured game brings its own plan`() {
        fun game(title: String, system: String = "switch") = LibraryItem("r", title, true, system = system)
        mapOf(
            game("Legend of Zelda, The - Link's Awakening") to CpuPlan.STEADY,
            game("The Legend of Zelda: Breath of the Wild") to CpuPlan.SAVER,
            game("The Legend of Zelda: Breath of the Wild", "wiiu") to CpuPlan.SAVER,
            app("com.totkrecompandroid") to CpuPlan.SAVER, app("com.botwrecomp.android") to CpuPlan.SAVER,
            app("dev.nxnative.android.peanuts") to CpuPlan.SAVER, app("dev.nxnative.android.evolved") to CpuPlan.NORMAL,
            game("Red Dead Redemption") to CpuPlan.BOOST, game("Red Dead Redemption 2") to CpuPlan.NORMAL,
            game("Super Mario Odyssey") to CpuPlan.NORMAL,
            game("Link's Awakening", "gbc") to CpuPlan.NORMAL, // the Game Boy one is not heavy
        ).forEach { (item, plan) -> assertEquals(item.toString(), plan, HeavyGames.cpuFor(item)) }
        assertEquals(PowerChoice(PowerProfile.BALANCED, 120), HeavyGames.modeFor(game("Super Mario Bros. Wonder")))
        assertNull(HeavyGames.modeFor(game("Link's Awakening", "gbc")))
    }

    @Test fun `light games and apps follow the console`() =
        listOf(rom("snes"), rom("ps2"), app("com.android.chrome"), app("com.tailscale.ipn")).forEach { assertNull(HeavyGames.modeFor(it)) }
}
