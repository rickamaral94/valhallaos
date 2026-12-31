package org.valhallaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.valhallaos.launcher.data.CoverEntry
import org.valhallaos.launcher.data.CoverMatch
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.data.RomSystems

class CoverMatchTest {
    private val match = CoverMatch(
        listOf(
            "Crash Bandicoot (USA)", "Crash Bandicoot 2 - Cortex Strikes Back (USA)", "Resident Evil (USA)",
            "Resident Evil 2 (USA) (Disc 1)", "Vigilante 8 (USA)", "Vigilante 8 (Japan)", "MediEvil II (USA)",
            "Simpsons, The - Hit _ Run (USA)", "LittleBigPlanet (USA)", "X-Men Origins - Wolverine (USA)",
            "Silent Hill (USA) (Demo)", "Silent Hill (USA)",
        ).map { CoverEntry(it, it) } + CoverEntry("Little Nightmares III", "BBNGA"),
    )

    private fun cover(file: String) = match.find(RomFiles.title(file))?.name

    @Test
    fun `finds the box behind the names files really have`() {
        assertEquals("Crash Bandicoot (USA)", cover("Crash Bandicoot (BR) (DUB) (T0.1) (www.site.com).cue"))
        assertEquals("Crash Bandicoot 2 - Cortex Strikes Back (USA)", cover("Crash Bandicoot 2 (Dublado).cue"))
        assertEquals("Resident Evil (USA)", cover("RE1 - Dublado (Fandub).cue"))
        assertEquals("Resident Evil 2 (USA) (Disc 1)", cover("Resident Evil 2 - Leon (BR).cue"))
        assertEquals("MediEvil II (USA)", cover("MediEvil 2 (PT).cue"))
        assertEquals("Simpsons, The - Hit _ Run (USA)", cover("The Simpsons Hit & Run (BR).iso"))
        assertEquals("LittleBigPlanet (USA)", cover("Little Big Planet (PT).iso"))
        assertEquals("X-Men Origins - Wolverine (USA)", cover("X-Men Origins - Wolverine (BR).iso"))
        assertEquals("Vigilante 8 (USA)", cover("Vigilante 8 (BR).cue"))
        assertEquals("Silent Hill (USA)", cover("Silent Hill 1 (BR).cue"))
        assertEquals("Little Nightmares III", cover("hr-bbnga.xci"))
    }

    @Test
    fun `no cover beats the wrong one`() {
        assertNull(cover("Vigilante 8 - 2nd Offensive (PT).cue"))
        assertNull(cover("Resident Evil 3 (BR).cue"))
        assertNull(cover("Homebrew.cue"))
    }

    @Test
    fun `portuguese disc tags and loose add-ons`() {
        assertEquals("Metal Gear Solid · Disco 2", RomFiles.title("Metal Gear Solid (Disco 2) (BR).cue"))
        val switch = RomSystems.byId("switch")!!
        assertEquals(
            listOf("v-game.nsp"),
            RomFiles.games(listOf("v-game.nsp", "v-game_v393216.nsp", "v-game_spanish_dlc.nsp"), switch),
        )
    }

    @Test
    fun `a file gets the game's name only when it is surely that game`() {
        val names = CoverMatch(
            listOf("BA3FA" to "Hades II", "ADM2B" to "Hades", "BPRWA" to "OCTOPATH TRAVELER 0", "BSYBA" to "EA SPORTS FC 27")
                .map { (code, name) -> CoverEntry(name, code) },
        )
        assertEquals("Hades II", names.official("v-hades ii"))
        assertEquals("Octopath Traveler 0", names.official("hr-bprwa"))
        assertNull(names.official("v-hades iii"))
        assertNull(names.official("hr-aaaaa"))
    }
}
