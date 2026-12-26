package org.valhallaos.launcher.data

import org.valhallaos.launcher.model.AppCategory
import org.valhallaos.launcher.model.AppEntry
import org.valhallaos.launcher.model.GameEntry
import org.valhallaos.launcher.model.LibraryKind
import org.valhallaos.launcher.model.PowerProfile
import org.valhallaos.launcher.model.PresetStatus

/**
 * Sample content for the skeleton, mirroring config/presets.json (games) and
 * config/apps.json (categories). Placeholder data only: entries may not be
 * installed, and launching checks that before firing any intent.
 */
object SampleLibrary {

    val games: List<GameEntry> = listOf(
        GameEntry(
            id = "botw-recomp",
            title = "Breath of the Wild (port recompilado)",
            packageName = "com.botwrecomp.android",
            kind = LibraryKind.PORT,
            profile = PowerProfile.PERFORMANCE,
            refreshHz = 120,
            turnipLabel = "Valhalla 19.2",
            presetStatus = PresetStatus.VERIFIED,
            lastPlayedLabel = "Continuar jogando",
            notes = "Preset medido no Odin: resolução interna 80%, frame cap 40. " +
                "Ponto de partida medido, não promessa de 60 fps.",
        ),
        GameEntry(
            id = "totk-recomp",
            title = "Tears of the Kingdom (port recompilado)",
            packageName = null, // package not pinned in config/presets.json yet
            kind = LibraryKind.PORT,
            profile = PowerProfile.PERFORMANCE,
            refreshHz = 120,
            turnipLabel = "Valhalla 19.2",
            presetStatus = PresetStatus.CANDIDATE,
            notes = "Candidato, não verificado: baseline de medição pendente.",
        ),
        GameEntry(
            id = "cronicas-da-mare",
            title = "Crônicas da Maré",
            packageName = null,
            kind = LibraryKind.ANDROID_GAME,
            profile = PowerProfile.ECO,
            refreshHz = 60,
            turnipLabel = null,
            notes = "RPG de mesa com IA (APK do Ricardo). Pacote a confirmar.",
        ),
    )

    val appCategories: List<AppCategory> = listOf(
        AppCategory(
            id = "internet",
            label = "Internet",
            description = "Navegador e comunicação",
            apps = listOf(
                AppEntry("browser", "Chrome / Navegador", "com.android.chrome", PowerProfile.BALANCED, 60),
                AppEntry("downloads", "Downloads", "com.android.providers.downloads.ui", PowerProfile.ECO, 60),
            ),
        ),
        AppCategory(
            id = "arquivos",
            label = "Arquivos",
            description = "Interno, cartão SD e USB",
            apps = listOf(
                AppEntry("files", "Arquivos", "com.android.documentsui", PowerProfile.ECO, 60),
                AppEntry("storage", "Armazenamento", "com.android.settings", PowerProfile.ECO, 60),
            ),
        ),
        AppCategory(
            id = "lojas",
            label = "Lojas e atualizações",
            description = "Instalar e manter apps",
            apps = listOf(
                AppEntry(
                    "play_store", "Google Play Store", "com.android.vending",
                    PowerProfile.BALANCED, 60,
                    notes = "Só existe com serviços Google reais (edição Full).",
                ),
                AppEntry("fdroid", "F-Droid", "org.fdroid.fdroid", PowerProfile.ECO, 60),
                AppEntry("obtainium", "Obtainium", "dev.imranr.obtainium", PowerProfile.ECO, 60),
                AppEntry("valhalla_ota", "Atualizações Valhalla OS", "org.valhallaos.updater", PowerProfile.ECO, 60),
            ),
        ),
        AppCategory(
            id = "midia",
            label = "Mídia",
            description = "Vídeo, música, fotos e streaming",
            apps = listOf(
                AppEntry("gallery", "Galeria", "org.lineageos.glimpse", PowerProfile.BALANCED, 60),
                AppEntry("music", "Música", "org.lineageos.twelve", PowerProfile.ECO, 60),
            ),
        ),
        AppCategory(
            id = "ferramentas",
            label = "Ferramentas",
            description = "Diagnóstico e manutenção",
            apps = listOf(
                AppEntry("turnip_manager", "Gerenciador Turnip", "org.valhallaos.turnip", PowerProfile.ECO, 60),
                AppEntry("performance", "Medir desempenho", "org.valhallaos.performance", PowerProfile.PERFORMANCE, 120),
                AppEntry("backup", "Backup de saves", "org.valhallaos.backup", PowerProfile.ECO, 60),
            ),
        ),
        AppCategory(
            id = "sistema",
            label = "Sistema",
            description = "Android completo quando precisar",
            apps = listOf(
                AppEntry("android_settings", "Configurações Android", "com.android.settings", PowerProfile.ECO, 60),
                AppEntry("valhalla_settings", "Configurações Valhalla OS", "org.valhallaos.settings", PowerProfile.ECO, 60),
            ),
        ),
    )
}
