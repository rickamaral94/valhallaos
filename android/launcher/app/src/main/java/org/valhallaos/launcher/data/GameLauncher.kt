package org.valhallaos.launcher.data

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import org.valhallaos.launcher.model.LibraryItem

/** Opens an app, or a ROM straight in its emulator. */
class GameLauncher(private val context: Context) {

    private val packageManager = context.packageManager

    fun installedEmulators(system: RomSystem): List<Emulator> =
        system.emulators.filter { componentOf(it) != null }

    private fun emulatorFor(system: RomSystem, preferred: String?): Emulator? {
        val selected = system.emulators.firstOrNull { it.label == preferred }
        if (selected != null && componentOf(selected) != null) return selected
        return system.emulators.firstOrNull { it != selected && componentOf(it) != null }
    }

    /** The app that [launch] would use. */
    fun packageFor(item: LibraryItem, preferredEmulator: String?): String? = item.packageName
        ?: RomSystems.byId(item.system)
            ?.let { emulatorFor(it, preferredEmulator) }
            ?.let { componentOf(it) }?.packageName

    /**
     * Brings an open app back exactly as a tap on its icon would: same task,
     * nothing reloaded. False when the app is gone.
     */
    fun resume(packageName: String): Boolean = try {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            ?.let(context::startActivity)
        intent != null
    } catch (e: SecurityException) {
        false
    } catch (e: ActivityNotFoundException) {
        false
    }

    /** Null when it opened, otherwise a message for the user. [displayId]: a TV to open it on. */
    fun launch(item: LibraryItem, preferredEmulator: String?, displayId: Int? = null): String? {
        val options = displayId?.let { ActivityOptions.makeBasic().setLaunchDisplayId(it).toBundle() }
        if (item.packageName != null && item.shortcut != null) return try {
            context.getSystemService(LauncherApps::class.java)
                .startShortcut(item.packageName, item.shortcut, null, options, Process.myUserHandle())
            null
        } catch (e: ActivityNotFoundException) {
            "Não foi possível abrir ${item.title}."
        } catch (e: IllegalStateException) {
            "Não foi possível abrir ${item.title}."
        } catch (e: SecurityException) {
            "Para abrir ${item.title} daqui, o Valhalla precisa ser a tela inicial."
        }
        val intent = if (item.packageName != null) {
            packageManager.getLaunchIntentForPackage(item.packageName)
                ?: return "${item.title} não está mais instalado."
        } else {
            val system = RomSystems.byId(item.system) ?: return "Console desconhecido."
            val emulator = emulatorFor(system, preferredEmulator)
                ?: return "Falta um emulador de ${system.label}. Instale: " +
                    system.emulators.joinToString(" ou ") { it.label } + "."
            romIntent(emulator, Uri.parse(item.uri))
                ?: return "${emulator.label} não consegue abrir jogos desta pasta."
        }
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options)
            null
        } catch (e: ActivityNotFoundException) {
            "Não foi possível abrir ${item.title}."
        } catch (e: SecurityException) {
            "Sem acesso ao arquivo. Adicione a pasta de ROMs de novo em Ajustes."
        }
    }

    private fun componentOf(emulator: Emulator): ComponentName? = emulator.components.asSequence()
        .map { ComponentName(it.substringBefore('/'), it.substringAfter('/')) }
        .firstOrNull {
            try {
                val info = packageManager.getActivityInfo(it, 0)
                info.exported && info.enabled && info.applicationInfo.enabled &&
                    (info.permission == null ||
                        context.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED)
            } catch (e: SecurityException) {
                false
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }

    internal fun romIntent(emulator: Emulator, rom: Uri): Intent? {
        val component = componentOf(emulator) ?: return null
        val intent = Intent(emulator.action).setComponent(component)
        emulator.category?.let(intent::addCategory)
        if (emulator.clearTask) {
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (emulator.wantsPath) {
            if (rom.authority != "com.android.externalstorage.documents") return null
            val document = try {
                DocumentsContract.getDocumentId(rom)
            } catch (e: IllegalArgumentException) {
                return null
            }
            val path = RomFiles.pathOf(document) ?: return null
            intent.putExtra(emulator.extra ?: "ROM", path)
        } else {
            if (emulator.extra != null) intent.putExtra(emulator.extra, rom.toString()) else intent.setData(rom)
            // Lends this one file to the emulator. Extras are not covered by
            // the grant flag, ClipData is.
            intent.clipData = ClipData.newRawUri(null, rom)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        emulator.core?.let { core ->
            val pkg = component.packageName
            intent.putExtra("LIBRETRO", "/data/data/$pkg/cores/${core}_libretro_android.so")
            intent.putExtra("CONFIGFILE", "/storage/emulated/0/Android/data/$pkg/files/retroarch.cfg")
        }
        if (component.packageName == "com.github.stenzek.duckstation") intent.putExtra("resumeState", false)
        return intent
    }
}
