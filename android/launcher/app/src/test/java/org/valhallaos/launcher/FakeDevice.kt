package org.valhallaos.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.io.File

/** Stands in for Android's storage provider: a set of file paths. */
class FakeStorage : ContentProvider() {
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? {
        if (!available) return null
        val parent = DocumentsContract.getDocumentId(uri)
        val cursor = MatrixCursor(p)
        files.filter { it.startsWith("$parent/") }
            .map { it.removePrefix("$parent/") }
            .groupBy { it.substringBefore('/') }
            .forEach { (name, inside) ->
                val folder = inside.any { '/' in it }
                cursor.addRow(arrayOf("$parent/$name", name, if (folder) Document.MIME_TYPE_DIR else "application/octet-stream"))
            }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val file = File.createTempFile("cover", ".png")
        file.outputStream().use {
            Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(0xFFB03060.toInt()) }.compress(Bitmap.CompressFormat.PNG, 90, it)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun onCreate() = true
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"
        val ROMS: Uri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "primary:ROMs")
        var available = true
        var files = emptyList<String>()
    }
}

/** A Portal with a controller in use, some apps, two emulators and ROMs. */
class FakeDevice(private val withGames: Boolean = true, private val holder: Boolean = false, private val stream: Boolean = false) : ExternalResource() {
    override fun before() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        Robolectric.buildContentProvider(FakeStorage::class.java).create(FakeStorage.AUTHORITY)
        FakeStorage.available = true
        FakeStorage.files = listOf(
            "snes/Chrono Trigger (USA).sfc",
            "snes/covers/Chrono Trigger (USA).png",
            "ps2/Okami (USA).iso",
            "ps2/Shadow of the Colossus.chd",
            "switch/Hades/Hades [0100].nsp",
            "gba/Metroid Fusion.gba",
            "psp/Lumines.iso",
            "Documentos/nota.iso",
        ).map { "primary:ROMs/$it" }
        install("com.android.settings", "Configurações")
        install("org.mozilla.firefox", "Firefox")
        install("xyz.aethersx2.android", "NetherSX2", "xyz.aethersx2.android.EmulationActivity", game = true)
        install("com.retroarch.aarch64", "RetroArch", "com.retroarch.browser.retroactivity.RetroActivityFuture")
        if (holder) install(HOLDER, "Peanuts Native", game = true)
        if (stream) install("psplay.grill.com", "PXPlay", game = true)
        if (withGames) install("com.exemplo.corrida", "Ágil Corrida", game = true)
    }

    companion object {
        /** Holds several native ports. */
        const val HOLDER = "dev.nxnative.android.peanuts"
    }

    @Suppress("DEPRECATION") // the replacement drops activities added by installPackage
    private fun install(pkg: String, label: String, activity: String = "$pkg.Main", game: Boolean = false) {
        val app = ApplicationInfo().apply {
            packageName = pkg
            nonLocalizedLabel = label
            flags = ApplicationInfo.FLAG_INSTALLED
            category = if (game) ApplicationInfo.CATEGORY_GAME else ApplicationInfo.CATEGORY_UNDEFINED
        }
        val main = ActivityInfo().apply {
            packageName = pkg
            name = activity
            exported = true
            applicationInfo = app
            nonLocalizedLabel = label
        }
        val manager = shadowOf(InstrumentationRegistry.getInstrumentation().targetContext.packageManager)
        manager.installPackage(
            PackageInfo().apply {
                packageName = pkg
                applicationInfo = app
                activities = arrayOf(main)
            },
        )
        manager.setApplicationIcon(pkg, ColorDrawable(0xFF3FA9F5.toInt()))
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = ResolveInfo().apply { activityInfo = main }
        manager.addResolveInfoForIntent(launcher, resolved)
        manager.addResolveInfoForIntent(Intent(launcher).setPackage(pkg), resolved) // getLaunchIntentForPackage
    }
}
