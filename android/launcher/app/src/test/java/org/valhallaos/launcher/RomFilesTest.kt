package org.valhallaos.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.valhallaos.launcher.data.RomFiles
import org.valhallaos.launcher.data.RomSystems

/** Pure JVM tests for ROM names, folders and the emulator table. */
class RomFilesTest {

    private fun games(system: String, vararg names: String) =
        RomFiles.games(names.toList(), RomSystems.byId(system)!!)

    @Test
    fun titlesAreReadable() {
        assertEquals("The Legend of Zelda", RomFiles.title("Legend of Zelda, The (USA) [!].sfc"))
        assertEquals("Chrono Trigger", RomFiles.title("Chrono_Trigger.smc"))
        assertEquals("Final Fantasy VII · Disco 2", RomFiles.title("Final Fantasy VII (USA) (Disc 2).chd"))
        assertEquals("(Demo)", RomFiles.title("(Demo).nes")) // never empty
    }

    @Test
    fun whatSitesAndGroupsLeaveIsNotTheName() {
        mapOf(
            "Cities Skylines Base eShop NSP.nsp" to "Cities Skylines",
            "The Legend of Zelda Breath of the Wild [01007EF00011E000] ROMSNS.COM.nsp" to "The Legend of Zelda Breath of the Wild",
            "MediEvil 2 (PT) (www.romsportugues.com).bin.ecm" to "MediEvil 2",
            "RE1 - Dublado (Nemesis Fandub).cue" to "Resident Evil 1",
            "RE Code Veronica X (BR).iso" to "Resident Evil Code Veronica X",
            "Resident Evil 3 DUB (BR) (T2.0).cue" to "Resident Evil 3",
            "Memórias Despedaçadas PSP (BR-USA).iso" to "Memórias Despedaçadas",
            "Driver 2 DUB (Disco 1).cue" to "Driver 2 · Disco 1",
            // names that only look like it
            "V-Rally 3.gba" to "V-Rally 3", "Reel Fishing.cue" to "Reel Fishing", "Dub Dash.nsp" to "Dub Dash",
            "Base Jumping.cue" to "Base Jumping", "Need for Speed - ProStreet.iso" to "Need for Speed - ProStreet",
        ).forEach { (file, name) ->
            assertEquals(name, RomFiles.title(file))
            assertEquals(name, RomFiles.tidy(name))
        }
        assertEquals("hades ii", RomFiles.released(RomFiles.title("v-hades_ii.nsp")))
        assertEquals(null, RomFiles.released("V-Rally 4"))
        assertEquals("Some Game III", RomFiles.written("some game iii"))
        assertEquals(null, RomFiles.written("bprwa")) // a code nobody knows
    }

    @Test
    fun hidesTracksButKeepsLooseBins() {
        assertEquals(
            listOf("Crash.cue", "Outro.bin"),
            games("psx", "Crash.cue", "Crash (Track 1).bin", "Crash (Track 2).bin", "Outro.bin", "leia.txt"),
        )
        assertEquals(listOf("Jogo.gdi"), games("dreamcast", "Jogo.gdi", "track01.bin", "track02.raw"))
    }

    @Test
    fun playlistHidesOnlyItsOwnDiscs() {
        assertEquals(
            listOf("Final Fantasy VII.m3u", "Final Fantasy VIII (Disc 1).chd", "Final Fantasy Tactics.chd"),
            games(
                "psx", "Final Fantasy VII.m3u", "Final Fantasy VII (USA) (Disc 1).chd",
                "Final Fantasy VII (USA) (Disc 2).chd", "Final Fantasy VIII (Disc 1).chd", "Final Fantasy Tactics.chd",
            ),
        )
    }

    @Test
    fun hidesBiosAndAddOns() {
        assertEquals(listOf("mslug.zip"), games("neogeo", "neogeo.zip", "mslug.zip"))
        assertEquals(listOf("Jogo.nsp"), games("switch", "Jogo.nsp", "Jogo [UPD].nsp", "Jogo [DLC 1].nsp"))
    }

    @Test
    fun recognizesFolderNames() {
        for ((folder, id) in listOf(
            "snes" to "snes", "PS2" to "ps2", "3ds" to "n3ds", "Nintendo - Game Boy" to "gb",
            "Nintendo 64" to "n64", "Sony - PlayStation 2" to "ps2", "Mega Drive" to "megadrive",
            "GameCube" to "gc", "psx" to "psx",
        )) {
            assertEquals(folder, id, RomSystems.forFolder(folder)?.id)
        }
        assertNull(RomSystems.forFolder("Documentos"))
    }

    @Test
    fun emulatorTableIsWellFormed() {
        assertEquals(RomSystems.all.size, RomSystems.all.map { it.id }.toSet().size)
        val folders = RomSystems.all.flatMap { s -> s.folders.map { it to s.id } }
        assertEquals("a folder name maps to one console", folders.size, folders.map { it.first }.toSet().size)
        for (system in RomSystems.all) {
            assertTrue(system.id, system.extensions.isNotEmpty() && system.emulators.isNotEmpty())
            for (component in system.emulators.flatMap { it.components }) {
                assertTrue(component, Regex("""[\w.]+/[\w.]+\.\w+""").matches(component))
            }
        }
    }

    @Test
    fun pathsForEmulatorsWithoutContentUris() {
        assertEquals("/storage/emulated/0/ROMs/snes/a.sfc", RomFiles.pathOf("primary:ROMs/snes/a.sfc"))
        assertEquals("/storage/1A2B-3C4D/ROMs/a.sfc", RomFiles.pathOf("1A2B-3C4D:ROMs/a.sfc"))
        assertNull(RomFiles.pathOf("msf:12"))
    }

    @Test
    fun rejectsInvalidRelativePaths() {
        for (name in listOf("primary:/rom", "primary:rom/../other", "primary:rom//file", "primary:rom/.")) {
            assertNull(RomFiles.pathOf(name))
        }
    }

    @Test
    fun picturesFitBothDimensionsWithoutUpscaling() {
        assertEquals(420 to 560, org.valhallaos.launcher.ui.boundedSize(1200, 1600, 420, 640))
        assertEquals(1 to 640, org.valhallaos.launcher.ui.boundedSize(1, 80000, 420, 640))
        assertEquals(80 to 60, org.valhallaos.launcher.ui.boundedSize(80, 60, 420, 640))
    }
}
