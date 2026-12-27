package org.valhallaos.launcher.data

import java.text.Normalizer

/** Pure file-name rules, so they can be tested without Android. */
object RomFiles {
    private const val DISC = " · Disco "
    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp")
    private val trackExtensions = setOf("bin", "img", "raw", "wav", "sub")
    private val sheetExtensions = setOf("cue", "ccd")
    private val biosNames = setOf("neogeo", "pgm", "qsound", "bios", "decocass", "isgsm", "skns", "nmk004")
    private val tags = Regex("""\s*[(\[][^)\]]*[)\]]""")
    private val discTag = Regex("""[(\[](?:disco?|disk|cd)\s*(\w+)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val trailingArticle = Regex("""^(.*), (The|A|An)\b(.*)$""")
    private val addOn = Regex("""\[(?:upd|update|dlc)\b|[_ ]dlc\.\w+$|[_ ]v\d{5,}\.\w+$""", RegexOption.IGNORE_CASE)
    private val volumeId = Regex("[0-9A-Fa-f-]{4,}")
    private val artSuffix = Regex("-(?:image|thumb|boxart|cover)$")

    private val accents = Regex("\\p{M}+")
    val panoramaFolders = listOf("fanart", "backgrounds", "screenshots")
    val artFolders = listOf(
        "covers", "boxart", "box2dfront", "box", "images", "downloadedimages", "media", "miximages",
    )
    val skippedFolders = setOf(
        "bios", "saves", "save", "states", "updates", "update", "dlc", "cheats", "manuals", "videos",
        "savedata", "textures", // PPSSPP keeps thousands of files next to the games
    )

    fun extension(name: String) = name.substringAfterLast('.', "").lowercase()
    fun baseName(name: String) = name.substringBeforeLast('.')
    fun isImage(name: String) = extension(name) in imageExtensions

    /** Key shared by "Game (USA).iso" and its picture "Game (USA)-image.png". */
    fun artKey(name: String) = baseName(name).lowercase().replace(artSuffix, "")

    /**
     * The files of one folder that are games: known extension, without the
     * tracks behind a .cue/.gdi, the discs behind an .m3u, BIOS sets or
     * update/DLC packages.
     */
    fun games(names: List<String>, system: RomSystem): List<String> {
        val hasGdi = names.any { extension(it) == "gdi" } // tracks are just "track01.bin"
        val sheets = names.filter { extension(it) in sheetExtensions }.map { baseName(it).lowercase() }
        val playlists = names.filter { extension(it) == "m3u" && "m3u" in system.extensions }
            .map { title(it) }.toSet()
        return names.filter { name ->
            val ext = extension(name)
            val base = baseName(name).lowercase()
            ext in system.extensions &&
                !name.startsWith(".") &&
                !(ext in trackExtensions && (hasGdi || sheets.any { base.startsWith(it) })) &&
                !(ext != "m3u" && title(name).let { DISC in it && it.substringBefore(DISC) in playlists }) &&
                base !in biosNames &&
                !addOn.containsMatchIn(name)
        }
    }

    /** "Legend of Zelda, The (USA) [!].sfc" → "The Legend of Zelda". */
    fun title(fileName: String): String {
        val base = baseName(fileName).replace('_', ' ')
        val disc = discTag.find(base)?.groupValues?.get(1)
        val clean = base.replace(tags, "").replace(trailingArticle, "$2 $1$3").trim().ifEmpty { base.trim() }
        return if (disc == null) clean else "$clean$DISC$disc"
    }

    /** Accent- and case-insensitive text for search and sorting. */
    fun searchable(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(accents, "").lowercase()

    /**
     * Real path behind a storage-provider document id ("primary:ROMs/a.sfc",
     * "1A2B-3C4D:ROMs/a.sfc"), for emulators that only take paths.
     */
    fun pathOf(documentId: String): String? {
        val volume = documentId.substringBefore(':', "")
        val relative = documentId.substringAfter(':', "")
        if (relative.isEmpty() || !(volume == "primary" || volumeId.matches(volume))) return null
        if (relative.split('/').any { it.isEmpty() || it == "." || it == ".." || '\u0000' in it }) return null
        val root = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
        return "$root/$relative"
    }
}
