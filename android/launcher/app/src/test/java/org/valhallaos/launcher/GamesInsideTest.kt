package org.valhallaos.launcher

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.valhallaos.launcher.data.HeavyGames
import org.valhallaos.launcher.data.Library
import org.valhallaos.launcher.data.isNative
import org.valhallaos.launcher.model.CpuPlan

/** An app that holds several native ports: each game gets its own card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GamesInsideTest {
    @get:Rule
    val device = FakeDevice(holder = true)

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val apps get() = shadowOf(context.getSystemService(LauncherApps::class.java))

    private fun offer(id: String, name: String) = apps.addDynamicShortcut(
        ShortcutInfo.Builder(context.createPackageContext(FakeDevice.HOLDER, 0), id).setShortLabel(name.take(8) + "…").setLongLabel(name)
            .setIntent(Intent(Intent.ACTION_MAIN)).build(),
    )

    @Before
    fun games() {
        offer("game-0100C49025D3E000", "EA SPORTS FC 27")
        offer("game-0100152000022000", "Mario Kart 8 Deluxe")
        offer("setup", "Run setup again")
    }

    @After
    fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun library() = Library(context).also { runBlocking { it.refreshApps() } }

    @Test
    fun eachGameHasItsOwnNativeCard() {
        apps.setHasShortcutHostPermission(true)
        val library = library()
        val inside = library.games.filter { it.shortcut != null }
        assertEquals(listOf("EA SPORTS FC 27", "Mario Kart 8 Deluxe"), inside.map { it.title })
        assertTrue(inside.all { it.isNative && HeavyGames.isHeavy(it) && HeavyGames.cpuFor(it) == CpuPlan.SAVER })
        assertTrue("the app itself is with the applications", library.apps.any { it.id == "app:${FakeDevice.HOLDER}" })

        library.setStored(inside.first(), true)
        assertFalse(library.games.any { it.title == "EA SPORTS FC 27" })
        assertEquals(listOf("EA SPORTS FC 27"), library().stored.map { it.title })
    }

    /** On the console three games showed Peanuts' icon: their pictures were noted, but gone from disk. */
    @Test
    fun aCoverGoneFromDiskIsForgotten() = runBlocking {
        apps.setHasShortcutHostPermission(true)
        val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        val kept = java.io.File(context.filesDir, "kept").apply { writeText("x") }
        val (fc, mario) = listOf("0100C49025D3E000", "0100152000022000").map { "auto:app:${FakeDevice.HOLDER}#game-$it" }
        prefs.edit().putString(fc, "file://${context.filesDir}/lost").putString(mario, "file://$kept").commit()
        val library = library()
        library.findCovers()
        assertFalse(prefs.contains(fc) && prefs.getString(fc, "")!!.endsWith("/lost"))
        assertEquals("file://$kept", library.games.first { it.title == "Mario Kart 8 Deluxe" }.cover)
    }

    @Test
    fun withoutBeingTheHomeTheAppKeepsItsCard() {
        apps.setHasShortcutHostPermission(false)
        val library = library()
        assertNotNull(library.games.firstOrNull { it.id == "app:${FakeDevice.HOLDER}" })
        assertFalse(library.games.any { it.shortcut != null })
    }
}
