package org.valhallaos.launcher.data

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import org.valhallaos.launcher.model.LibraryItem
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Where box art comes from. Nothing about the person or the console is sent:
 * the sites only see which picture is asked for.
 *
 * - libretro-thumbnails, on GitHub: one public repository per console.
 * - GameTDB.com for Switch and PS3, which the first lacks. Its list of names
 *   ships inside the app (assets/covers), so only the pictures are fetched.
 *   One box it lacks comes from LaunchBox.
 */
class CoverSources(private val context: Context) {

    /** The console and title to look for; null when there is nothing to ask. */
    fun question(item: LibraryItem): Pair<String, String>? = when {
        item.shortcut != null -> "switch" to item.title // the apps that hold games only hold Switch ones
        item.packageName != null -> PORTS[item.packageName]
        item.system != null && (item.system in LIBRETRO || item.system in GAMETDB) -> item.system to item.title
        else -> null
    }

    /** Names come with the app only for these: nothing is asked of the internet. */
    fun knowsNames(system: String?) = system in GAMETDB

    @Throws(IOException::class)
    fun index(system: String): CoverMatch {
        if (system in GAMETDB) {
            return CoverMatch(
                context.assets.open("covers/$system.txt").bufferedReader().useLines { lines ->
                    lines.map { CoverEntry(it.substringAfter('\t'), it.substringBefore('\t')) }.toList()
                },
            )
        }
        val file = File(context.cacheDir, "covers-$system.txt")
        if (!file.exists() || System.currentTimeMillis() - file.lastModified() > MONTH_MS) {
            val repo = LIBRETRO.getValue(system)
            val url = "https://api.github.com/repos/libretro-thumbnails/$repo/git/trees/master:Named_Boxarts"
            val tree = try {
                JSONObject(String(download(url, 16 * MB))).getJSONArray("tree")
            } catch (e: org.json.JSONException) {
                throw IOException(e)
            }
            val names = (0 until tree.length()).map { tree.getJSONObject(it).getString("path") }
            val temp = File(file.path + ".tmp")
            temp.writeText(names.filter { it.endsWith(".png") }.joinToString("\n"))
            temp.renameTo(file)
        }
        return CoverMatch(file.readLines().map { CoverEntry(it.removeSuffix(".png"), it) })
    }

    /** The picture's bytes, or null when the source does not have it. */
    @Throws(IOException::class)
    fun picture(system: String, entry: CoverEntry): ByteArray? {
        if (system in GAMETDB) {
            BOXES[entry.ref]?.let { box ->
                try {
                    return download(box, 4 * MB)
                } catch (e: IOException) {
                    // gone from there: as any other game
                }
            }
            var card: ByteArray? = null
            regions(entry.ref).forEach { region ->
                try {
                    val bytes = download("https://art.gametdb.com/$system/coverM/$region/${entry.ref}.jpg", 4 * MB)
                    if (system != "switch" || !ShopCover.isOne(bytes)) return bytes
                    if (card == null) card = bytes
                } catch (e: Missing) {
                    // the next region may have it
                }
            }
            return card?.let(ShopCover::art)
        }
        var name = entry.ref
        repeat(2) {
            val bytes = try {
                download(
                    "https://raw.githubusercontent.com/libretro-thumbnails/${LIBRETRO.getValue(system)}" +
                        "/master/Named_Boxarts/${Uri.encode(name)}",
                    4 * MB,
                )
            } catch (e: Missing) {
                return null
            }
            if (bytes.size > 512) return bytes
            name = String(bytes).trim() // a link in the repository: the text is the real name
        }
        return null
    }

    private fun regions(id: String) = when {
        id.length == 5 -> listOf("US", "EN", "JA", "DE")
        id[2] == 'U' -> listOf("US")
        id[2] == 'E' -> listOf("EN")
        else -> listOf("JA", "US")
    }

    private class Missing : IOException()

    private fun download(url: String, limit: Int): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "ValhallaLauncher")
            val code = connection.responseCode
            if (code == 404) throw Missing()
            if (code != 200) throw IOException("HTTP $code")
            val out = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > limit) throw IOException("grande demais")
                }
            }
            return out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val MB = 1024 * 1024
        const val MONTH_MS = 30L * 24 * 60 * 60 * 1000
        val GAMETDB = setOf("switch", "ps3")

        /** Sold in a box, which GameTDB does not have: LaunchBox's picture of it. */
        val BOXES = mapOf("BA3FA" to "https://images.launchbox-app.com/6af357db-b3b5-460d-a3f8-1891aa5ef0cb.jpg") // Hades II

        /** Console games that run as an Android app here, and whose box they came in. */
        val PORTS = mapOf(
            "com.botwrecomp.android" to ("switch" to "The Legend of Zelda: Breath of the Wild"),
            "com.totkrecompandroid" to ("switch" to "The Legend of Zelda: Tears of the Kingdom"),
            "com.gtavport.app" to ("ps3" to "Grand Theft Auto V"),
        )
        val LIBRETRO = mapOf(
            "wiiu" to "Nintendo_-_Wii_U",
            "wii" to "Nintendo_-_Wii",
            "gc" to "Nintendo_-_GameCube",
            "n3ds" to "Nintendo_-_Nintendo_3DS",
            "nds" to "Nintendo_-_Nintendo_DS",
            "n64" to "Nintendo_-_Nintendo_64",
            "snes" to "Nintendo_-_Super_Nintendo_Entertainment_System",
            "nes" to "Nintendo_-_Nintendo_Entertainment_System",
            "gba" to "Nintendo_-_Game_Boy_Advance",
            "gbc" to "Nintendo_-_Game_Boy_Color",
            "gb" to "Nintendo_-_Game_Boy",
            "ps2" to "Sony_-_PlayStation_2",
            "psx" to "Sony_-_PlayStation",
            "psp" to "Sony_-_PlayStation_Portable",
            "dreamcast" to "Sega_-_Dreamcast",
            "saturn" to "Sega_-_Saturn",
            "megadrive" to "Sega_-_Mega_Drive_-_Genesis",
            "segacd" to "Sega_-_Mega-CD_-_Sega_CD",
            "sega32x" to "Sega_-_32X",
            "mastersystem" to "Sega_-_Master_System_-_Mark_III",
            "gamegear" to "Sega_-_Game_Gear",
            "pcengine" to "NEC_-_PC_Engine_-_TurboGrafx_16",
            "atari2600" to "Atari_-_2600",
            "ngpc" to "SNK_-_Neo_Geo_Pocket_Color",
            "wonderswan" to "Bandai_-_WonderSwan",
            "xbox360" to "Microsoft_-_Xbox_360",
        )
    }
}
