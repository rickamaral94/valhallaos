package org.valhallaos.launcher

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import org.valhallaos.launcher.ui.ArtLoader
import org.valhallaos.launcher.ui.Artwork
import org.valhallaos.launcher.ui.Tint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.data.GameLauncher
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.OpenWindows
import org.valhallaos.launcher.model.LibraryItem

/** Scanning, persistence and the exact intents sent to emulators. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryTest {

    @get:Rule
    val device = FakeDevice()

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var library: Library

    @Before
    fun scan() = runBlocking {
        library = Library(context)
        library.refreshApps()
        library.addFolder(FakeStorage.ROMS)
        assertEquals("6 jogos de console na biblioteca.", library.rescan())
    }

    private fun game(title: String): LibraryItem = library.games.first { it.title == title }

    private fun launch(title: String, emulator: String? = null): Intent? {
        assertNull(GameLauncher(context).launch(game(title), emulator))
        return shadowOf(context as android.app.Application).nextStartedActivity
    }

    /** Compose queues one notice per change here; dropping it would freeze the next UI test. */
    @After
    fun deliverPendingNotices() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun findsAndroidGamesAndRomsInOrder() {
        assertEquals(
            listOf("Ágil Corrida", "Chrono Trigger", "Hades", "Lumines", "Metroid Fusion", "Okami", "Shadow of the Colossus"),
            library.games.map { it.title },
        )
        assertEquals(listOf("Configurações", "Firefox", "NetherSX2", "RetroArch"), library.apps.map { it.title })
        assertNotNull(game("Chrono Trigger").cover)
        assertNull(game("Okami").cover)
    }

    @Test
    fun choicesAndRomsSurviveARestart() = runBlocking {
        library.toggleFavorite(game("Okami"))
        library.markPlayed(game("Hades"))
        library.markPlayed(game("Okami"))
        library.setIsGame(library.apps.first { it.title == "Firefox" }, true)
        FakeStorage.available = false // reopening must not need the folders
        val reopened = Library(context)
        reopened.refreshApps()
        assertEquals(library.games, reopened.games)
        assertTrue(reopened.games.any { it.title == "Firefox" })
        assertEquals(setOf(game("Okami").id), reopened.favorites)
        assertEquals(listOf(game("Okami").id, game("Hades").id), reopened.recent.filter { it.isNotEmpty() })
    }

    @Test
    fun removedCardKeepsTheLibrary() = runBlocking {
        val before = library.games
        FakeStorage.available = false
        assertTrue(library.rescan().contains("cartão SD"))
        assertEquals(before, library.games)
    }

    @Test
    fun removingAFolderForgetsItsGames() = runBlocking {
        library.removeFolder(library.folders.single())
        assertEquals(listOf("Ágil Corrida"), library.games.map { it.title })
        val reopened = Library(context)
        reopened.refreshApps()
        assertEquals(listOf("Ágil Corrida"), reopened.games.map { it.title })
    }

    @Test
    fun ps2GetsAContentUriItMayRead() {
        val intent = launch("Okami")!!
        assertEquals("xyz.aethersx2.android.EmulationActivity", intent.component!!.className)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertEquals(game("Okami").uri, intent.getStringExtra("bootPath"))
        assertEquals(Uri.parse(game("Okami").uri), intent.clipData!!.getItemAt(0).uri)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertFalse(intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0)
    }

    @Test
    fun retroArchGetsAPathAndACore() {
        val intent = launch("Chrono Trigger")!!
        assertEquals("com.retroarch.aarch64", intent.component!!.packageName)
        assertEquals("/storage/emulated/0/ROMs/snes/Chrono Trigger (USA).sfc", intent.getStringExtra("ROM"))
        assertEquals(
            "/data/data/com.retroarch.aarch64/cores/snes9x_libretro_android.so",
            intent.getStringExtra("LIBRETRO"),
        )
    }

    @Test
    fun androidGameOpensAndMissingEmulatorIsExplained() {
        assertEquals("com.exemplo.corrida", launch("Ágil Corrida")!!.component!!.packageName)
        val message = GameLauncher(context).launch(game("Hades"), null)
        assertEquals("Falta um emulador de Nintendo Switch. Instale: Eden ou Kenji-NX.", message)
    }

    @Test
    fun anOpenGameSurvivesTheLauncherBeingEndedButNotAReboot() {
        val okami = game("Okami")
        library.markOpened(okami, "xyz.aethersx2.android")
        val restarted = Library(context).apply { homePressed(); shown() }
        assertEquals(okami.id, restarted.openGame?.id)
        assertEquals("xyz.aethersx2.android", restarted.openGame?.packageName)
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 7)
        assertNull(Library(context).apply { homePressed(); shown() }.openGame)
    }

    /** Seen on the Odin: Eden's process was there, its page was not (31/12/2026). */
    /** Android counts a new start only after its first screens: the lock screen came before. */
    @Test
    fun theLockScreenNamesNoGameFromBeforeTheReboot() {
        library.markOpened(game("Okami"), "xyz.aethersx2.android")
        assertEquals("Okami", Library.openTitle(context))
        val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        prefs.edit().putLong("launchedAt", System.currentTimeMillis() - 60 * 60 * 1000L).commit()
        assertNull(Library.openTitle(context))
        assertNull(Library(context).apply { homePressed(); shown() }.openGame)
    }

    @Test
    fun aGameWithoutAPageIsNotOpen() = runBlocking {
        library.markOpened(game("Okami"), "xyz.aethersx2.android")
        library.homePressed()
        val dump = "ActivityRecord{202153615 u0 org.valhallaos.launcher/.MainActivity t20}"
        library.forgetClosedGame { OpenWindows.parse("Can't find service: window", "org.valhallaos.launcher") }
        assertEquals("nothing could be read", "xyz.aethersx2.android", library.openGame?.packageName)
        library.forgetClosedGame { OpenWindows.parse("$dump\n  ActivityRecord{1f u0 xyz.aethersx2.android/.EmulationActivity t21}", "org.valhallaos.launcher") }
        assertEquals("behind the launcher", "xyz.aethersx2.android", library.openGame?.packageName)
        library.forgetClosedGame { OpenWindows.parse(dump, "org.valhallaos.launcher") }
        assertNull(library.openGame)
        assertNull(Library(context).apply { homePressed(); shown() }.openGame)
    }

    @Test
    fun localPanoramaSurvivesRestartAndNeverReplacesCover() = runBlocking {
        FakeStorage.files += listOf(
            "primary:ROMs/snes/screenshots/Chrono Trigger (USA).png",
            "primary:ROMs/snes/fanart/Chrono Trigger (USA).webp",
            "primary:ROMs/snes/fanart/Not a game.sfc",
        )
        assertEquals("6 jogos de console na biblioteca.", library.rescan())
        val item = game("Chrono Trigger")
        assertTrue(Uri.decode(item.panorama!!).contains("/fanart/"))
        assertTrue(Uri.decode(item.cover!!).contains("/covers/"))
        FakeStorage.available = false
        val reopened = Library(context)
        reopened.refreshApps()
        assertEquals(item, reopened.find(item.id))
    }

    @Test
    fun badDocumentDoesNotStartPathOnlyEmulator() {
        val launcher = GameLauncher(context)
        val rom = game("Chrono Trigger")
        for (uri in listOf("content://other/document/primary%3Afoo", "content://com.android.externalstorage.documents/invalid")) {
            assertNotNull(launcher.launch(rom.copy(uri = uri), null))
        }
        assertNull(shadowOf(context as android.app.Application).nextStartedActivity)
    }

    @Test
    fun privateEmulatorActivityIsIgnored() {
        val pkg = "xyz.aethersx2.android"
        val manager = context.packageManager
        val info = manager.getPackageInfo(pkg, android.content.pm.PackageManager.GET_ACTIVITIES)
        info.activities!!.first().exported = false
        shadowOf(manager).installPackage(info)
        assertNull(GameLauncher(context).packageFor(game("Okami"), null))
    }

    @Test
    fun panelReadsOnlyStatusAndHandlesOldServices() = runBlocking {
        val base = """{"ok":true,"global":"balanced","global_hz":60,"session":"","effective":"balanced",
            "refresh_hz":60,"verified":true,"limited":false,"note":"","cpu_mhz":2726,"gpu_mhz":550,
            "temp_c":42,"fan_level":3,"battery":70,"ultra":true}"""
        var answer = base
        val service = org.valhallaos.launcher.supervisor.OsSupervisorClient(
            exchange = { assertEquals("status", it); answer },
            refreshRate = { _, _ -> error("read-only sample must not write screen settings") },
        )
        val power = org.valhallaos.launcher.supervisor.Power(service)
        assertNull(power.sample()!!.gpuNowMhz)
        answer = base.dropLast(1) + ""","cpu_now_mhz":1651,"gpu_now_mhz":348,"sensor_ok":false}"""
        val sample = power.sample()!!
        assertEquals(1651, sample.cpuNowMhz)
        assertEquals(348, sample.gpuNowMhz)
        assertNull(sample.temperatureC)
        answer = "bad data"
        assertNull(power.sample())
    }

    @Test
    fun imageCacheYieldsToGameAndRejectsLateLoads() {
        val art = Artwork(Bitmap.createBitmap(400, 500, Bitmap.Config.ARGB_8888).asImageBitmap(),
            Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).asImageBitmap(), Tint(Color.White, Color.Black))
        ArtLoader.pressure()
        ArtLoader.foreground(false)
        try {
            val ticket = ArtLoader.ticket()
            repeat(20) { ArtLoader.keep("art$it", art, ticket) }
            ArtLoader.keepWide("banner", art.picture, ticket)
            assertTrue(ArtLoader.retainedKiB() > 15000)
            ArtLoader.background()
            val hidden = ArtLoader.retainedKiB()
            assertTrue(hidden in 1..4096)
            ArtLoader.keepWide("late", art.picture, ticket)
            assertEquals(hidden, ArtLoader.retainedKiB())
            ArtLoader.foreground(true)
            assertEquals(0, ArtLoader.retainedKiB())
            ArtLoader.keep("stale", art, ticket)
            assertEquals(0, ArtLoader.retainedKiB())
            ArtLoader.foreground(false)
            ArtLoader.keep("fresh", art, ArtLoader.ticket())
            assertTrue(ArtLoader.retainedKiB() > 0)
            ArtLoader.pressure()
            assertEquals(0, ArtLoader.retainedKiB())
        } finally {
            ArtLoader.foreground(false)
        }
    }
}
