package org.valhallaos.launcher.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** An item opened from here and the app (emulator or game) showing it. */
data class OpenGame(val id: String, val packageName: String)

/**
 * Games and apps on the device plus the user's choices about them. ROMs are
 * cached so the launcher opens instantly and folders are only read again when
 * asked. Properties are Compose state; call from the main thread.
 */
class Library(private val context: Context) {

    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val cache = File(context.filesDir, "roms.json")
    private val installed = InstalledAppsRepository(context)
    private val scanner = RomScanner(context.contentResolver)
    private val scanLock = Mutex()
    private val coverSources = CoverSources(context)
    private val coverFolder = File(context.filesDir, "covers")
    private val coverLock = Mutex()
    private var named = false // the names kept from an earlier version

    private var androidApps by mutableStateOf<List<LibraryItem>>(emptyList())
    private var gamesInside by mutableStateOf<List<LibraryItem>>(emptyList())
    private var roms by mutableStateOf<List<LibraryItem>>(emptyList())

    /** False until the first load, so the UI does not flash "no games". */
    var loaded by mutableStateOf(false)
        private set
    var scanning by mutableStateOf(false)
        private set
    var folders by mutableStateOf(prefs.getStringSet("folders", null).orEmpty().sorted())
        private set
    var artFolder by mutableStateOf(prefs.getString("artFolder", null))
        private set
    var favorites by mutableStateOf(prefs.getStringSet("favorites", null).orEmpty().toSet())
        private set
    var recent by mutableStateOf(prefs.getString("recent", null)?.split('\n').orEmpty())
        private set

    /**
     * The game left open by pressing Home. Opening its ROM again would restart
     * it and lose whatever was not saved, so the UI offers to go back instead.
     */
    var openGame by mutableStateOf<OpenGame?>(null)
        private set
    private var launched = readLaunched()

    private var gameOverrides by mutableStateOf(overrides())
    private var covers by mutableStateOf(entries("cover:"))
    private var foundCovers by mutableStateOf(entries("auto:"))
    private var emulators by mutableStateOf(entries("emulator:"))

    /** Box art is fetched from the internet for games that have none. */
    var autoCovers by mutableStateOf(prefs.getBoolean("autoCovers", true))
        private set
    var findingCovers by mutableStateOf(false)
        private set
    private var power by mutableStateOf(entries("power:"))

    // Normalize once per title. A cover or category change does not change order.
    private val sorted by derivedStateOf {
        // An app whose games have their own cards is only the place to manage them.
        val holders = gamesInside.map { it.packageName }.toSet()
        (androidApps.map { if (it.packageName in holders) it.copy(isGame = false) else it } + gamesInside + roms).map { RomFiles.searchable(it.title) to it }
            .sortedBy { it.first }.map { it.second }
    }

    private val everything by derivedStateOf {
        val overrides = gameOverrides
        val pictures = covers
        val found = foundCovers
        sorted.map {
            val isGame = overrides[it.id] ?: it.isGame
            it.copy(isGame = isGame, cover = pictures[it.id] ?: it.cover ?: if (isGame) found[it.id] else null)
        }
    }
    private var storedIds by mutableStateOf(prefs.getStringSet("stored", null).orEmpty().toSet())

    /** Out of the library: ROMs kept only as files, because the native version is the one played. Nothing is moved or deleted. */
    val stored by derivedStateOf { everything.filter { it.isGame && isStored(it) } }
    val games by derivedStateOf { everything.filter { it.isGame && !isStored(it) } }
    val apps by derivedStateOf { everything.filter { !it.isGame } }

    fun find(id: String): LibraryItem? = everything.firstOrNull { it.id == id }

    /** Apps may be installed or removed at any time; ROMs come from the cache. */
    suspend fun refreshApps() {
        val changes = withContext(Dispatchers.IO) { installed.changes() }
        val apps = withContext(Dispatchers.IO) {
            timed("lista de programas") { if (changes == null && loaded) androidApps else installed.launchableApps() }
        }
        if (!loaded) roms = withContext(Dispatchers.IO) { readCache() }
        val inside = withContext(Dispatchers.IO) {
            installed.gamesInside(apps.mapNotNull { it.packageName }.filter(HeavyGames::holdsGames))
        }
        androidApps = apps
        gamesInside = inside
        installed.seen(changes) // only now: a cancelled read must be made again
        loaded = true
        if (!named) {
            val before = roms
            val after = withContext(Dispatchers.IO) { withNames(before) }
            if (roms === before && after != before) {
                roms = after
                withContext(Dispatchers.IO) { writeCache(after) }
            }
            named = true
        }
    }

    /** "v-hades ii" and "hr-bprwa" by the game's name. Only what is shown changes, never the file. */
    private fun withNames(items: List<LibraryItem>): List<LibraryItem> {
        val lists = mutableMapOf<String, CoverMatch>()
        return items.map { item ->
            val system = item.system
            val released = RomFiles.released(item.title)
            if (released == null || system == null || !coverSources.knowsNames(system)) return@map item
            val name = lists.getOrPut(system) { coverSources.index(system) }.official(item.title) ?: RomFiles.written(released)
            if (name == null) item else item.copy(title = name)
        }
    }

    /** Reads every folder again. Returns a message for the user. */
    suspend fun rescan(): String = scanLock.withLock {
        scanning = true
        try {
            val previous = roms
            var unavailable = 0
            val found = withContext(Dispatchers.IO) {
                val art = artFolder?.let { readable { scanner.scanArt(Uri.parse(it)) } }.orEmpty()
                folders.flatMap { folder ->
                    // Keep what we knew about a folder on a removed SD card.
                    readable { scanner.scan(Uri.parse(folder), art) }
                        ?: previous.filter { it.belongsTo(folder) }.also { unavailable++ }
                }.distinctBy { it.id }.let(::withNames)
            }
            roms = found.filter { rom -> folders.any { rom.belongsTo(it) } } // one may be gone by now
            val current = roms
            withContext(Dispatchers.IO) { writeCache(current) }
            when {
                unavailable > 0 -> "Uma pasta não pôde ser lida. O cartão SD está no lugar?"
                folders.isEmpty() -> "Nenhuma pasta de ROMs adicionada."
                found.isEmpty() -> "Nenhum jogo encontrado. Use uma pasta por console: snes, ps2, switch…"
                else -> "${found.size} jogos de console na biblioteca."
            }
        } finally {
            scanning = false
        }
    }

    fun addFolder(tree: Uri) {
        keepAccess(tree)
        folders = (folders + tree.toString()).distinct().sorted()
        prefs.edit().putStringSet("folders", folders.toSet()).apply()
    }

    /** Only forgets the folder; files are never touched. */
    fun removeFolder(folder: String) {
        folders = folders - folder
        roms = roms.filter { !it.belongsTo(folder) }
        prefs.edit().putStringSet("folders", folders.toSet()).apply()
        writeCache(roms)
        try {
            val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
            if (folder != artFolder) context.contentResolver.releasePersistableUriPermission(Uri.parse(folder), read)
        } catch (e: SecurityException) {
            // already taken back in Android's settings
        }
    }

    fun chooseArtFolder(tree: Uri) {
        keepAccess(tree)
        artFolder = tree.toString()
        prefs.edit().putString("artFolder", artFolder).apply()
    }

    fun setCover(item: LibraryItem, picture: Uri) {
        keepAccess(picture)
        prefs.edit().putString("cover:${item.id}", picture.toString()).apply()
        covers = entries("cover:")
    }

    fun toggleAutoCovers() {
        autoCovers = !autoCovers
        prefs.edit().putBoolean("autoCovers", autoCovers).apply()
    }

    /**
     * Fetches box art for the games without a picture; the person's own always
     * wins. [again] also retries what was not found lately. Stops between two
     * games when cancelled, so nothing is fetched while playing. Returns a
     * message for the user, or null when there was nothing to do.
     */
    suspend fun findCovers(again: Boolean = false): String? {
        if (!(autoCovers || again) || !coverLock.tryLock()) return null
        try {
            forgetLostCovers()
            val cards = shopCards()
            val now = System.currentTimeMillis()
            val tried = mutableSetOf<String>()
            var found = 0
            var missing = 0
            var offline = false
            while (true) { // folders added meanwhile bring more games
                val wanted = (games.filter { it.cover == null && (again || now - prefs.getLong("noCover:${it.id}", 0) > RETRY_MS) } +
                    everything.filter { it.id in cards }).filter { it.id !in tried }
                    .mapNotNull { item -> coverSources.question(item)?.let { item to it } }
                if (wanted.isEmpty()) break
                findingCovers = true
                val system = wanted.first().second.first
                val items = wanted.filter { it.second.first == system }
                tried += items.map { it.first.id }
                val index = withContext(Dispatchers.IO) { online { coverSources.index(system) } }
                if (index == null) {
                    offline = true
                    continue
                }
                items.chunked(AT_ONCE).forEach { some ->
                    val answers = coroutineScope {
                        some.map { (item, question) ->
                            async(Dispatchers.IO) { item to online { Picture(fetchCover(index, system, item, question.second)) } }
                        }.awaitAll()
                    }
                    val edit = prefs.edit()
                    answers.forEach { (item, answer) ->
                        when {
                            answer == null -> offline = true // no answer is not "there is none"
                            answer.uri == null -> {
                                missing++
                                edit.putLong("noCover:${item.id}", now)
                            }
                            else -> {
                                found++
                                edit.putString("auto:${item.id}", answer.uri).remove("noCover:${item.id}")
                                foundCovers = foundCovers + (item.id to answer.uri)
                            }
                        }
                    }
                    edit.apply()
                }
            }
            if (!offline) prefs.edit().putBoolean(CARDS_CHECKED, true).apply()
            if (tried.isEmpty()) return if (again) "Todos os jogos conhecidos já têm capa." else null
            return when {
                offline && found == 0 -> "Não foi possível buscar capas. O Wi-Fi está ligado?".takeIf { again }
                missing > 0 && (found > 0 || again) -> "$found capas novas; $missing jogos sem capa na internet."
                found > 0 -> "$found capas novas."
                else -> null
            }
        } finally {
            findingCovers = false
            coverLock.unlock()
        }
    }

    /** A picture noted but no longer on disk would hide the game behind its app's icon, and never be fetched again. */
    private suspend fun forgetLostCovers() {
        val lost = withContext(Dispatchers.IO) {
            foundCovers.filterValues { uri -> Uri.parse(uri).let { it.scheme == "file" && !File(it.path.orEmpty()).exists() } }.keys
        }
        if (lost.isEmpty()) return
        prefs.edit().apply { lost.forEach { remove("auto:$it") } }.apply()
        foundCovers = foundCovers - lost
    }

    /** Fetched before the launcher knew the eShop's red card: these are asked for again, once. */
    private suspend fun shopCards(): Set<String> {
        if (prefs.getBoolean(CARDS_CHECKED, false)) return emptySet()
        val mine = foundCovers.filterKeys { it !in covers }
        return withContext(Dispatchers.IO) {
            mine.filterValues { uri ->
                try {
                    ShopCover.isOne(File(Uri.parse(uri).path.orEmpty()).readBytes())
                } catch (e: IOException) {
                    false
                }
            }.keys
        }
    }

    private class Picture(val uri: String?)

    private fun fetchCover(index: CoverMatch, system: String, item: LibraryItem, title: String): String? =
        index.find(title)?.let { coverSources.picture(system, it) }?.let { keepCover(item, it) }

    private fun <T : Any> online(work: () -> T): T? = try {
        work()
    } catch (e: IOException) {
        null
    }

    private fun keepCover(item: LibraryItem, bytes: ByteArray): String {
        coverFolder.mkdirs()
        val base = MessageDigest.getInstance("SHA-1").digest(item.id.toByteArray()).joinToString("") { "%02x".format(it) }
        // A new picture under the old name would not be read again.
        val old = File(coverFolder, base)
        val name = if (old.exists()) "$base-2" else base
        val temp = File(coverFolder, "$name.tmp")
        val file = File(coverFolder, name)
        temp.writeBytes(bytes)
        if (!temp.renameTo(file)) throw IOException("não gravou $name")
        if (name != base) old.delete()
        return Uri.fromFile(file).toString()
    }

    fun toggleFavorite(item: LibraryItem) {
        favorites = if (item.id in favorites) favorites - item.id else favorites + item.id
        prefs.edit().putStringSet("favorites", favorites).apply()
    }

    fun isStored(item: LibraryItem) = (item.uri != null || item.shortcut != null) && item.id in storedIds

    fun setStored(item: LibraryItem, stored: Boolean) {
        storedIds = if (stored) storedIds + item.id else storedIds - item.id
        prefs.edit().putStringSet("stored", storedIds).apply()
    }

    fun setIsGame(item: LibraryItem, isGame: Boolean) {
        prefs.edit().putBoolean("game:${item.id}", isGame).apply()
        gameOverrides = overrides()
    }

    fun preferredEmulator(system: String?): String? = emulators[system]

    fun preferEmulator(system: String, label: String) {
        prefs.edit().putString("emulator:$system", label).apply()
        emulators = entries("emulator:")
    }

    /** Energy mode chosen for this item; null follows the console. */
    fun power(item: LibraryItem): PowerChoice? = power[item.id]?.let(PowerChoice::parse)

    fun setPower(item: LibraryItem, choice: PowerChoice?) {
        prefs.edit().apply {
            if (choice == null) remove("power:${item.id}") else putString("power:${item.id}", choice.save())
        }.apply()
        power = entries("power:")
    }

    /** Something has just been opened; kept on disk because Android may end the launcher meanwhile. */
    fun markOpened(item: LibraryItem, packageName: String) {
        launched = OpenGame(item.id, packageName)
        openGame = null
        prefs.edit().putString("launched", "${bootCount()}\n$packageName\n${item.id}")
            .putString("launchedTitle", item.title)
            .putBoolean(IN_FRONT, false)
            .putLong("launchedAt", System.currentTimeMillis()).apply()
    }

    /** Home was pressed: whatever was opened last is still there. */
    fun homePressed() {
        openGame = launched ?: openGame
        launched = null
    }

    /** The launcher is on screen. Without Home before it, the game closed itself. */
    fun shown() {
        prefs.edit().putBoolean(IN_FRONT, true).apply()
        if (launched != null) openGame = null
        launched = null
        if (openGame == null) prefs.edit().remove("launched").apply()
        forgetDeadGame()
    }

    /**
     * An app that was closed, updated or killed no longer holds the game: going
     * back to it would only show the emulator's own list. Android tells when an
     * app last ended to whoever holds DUMP (granted once, by adb); without it
     * the game is taken as still open, as before.
     */
    fun forgetDeadGame() {
        val open = openGame ?: return
        val since = prefs.getLong("launchedAt", 0L).takeIf { it > 0 } ?: return
        val ended = try {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(open.packageName, 0, MAX_EXITS)
                .any { it.processName == open.packageName && it.timestamp > since }
        } catch (e: SecurityException) {
            false
        }
        if (ended) closed()
    }

    /** The app may go on without the game's page: then there is nothing to go back to. */
    suspend fun forgetClosedGame(read: () -> Set<String>? = { OpenWindows.read(context.packageName) }) {
        val open = openGame ?: return
        val pages = withContext(Dispatchers.IO) { read() } ?: return
        if (open.packageName !in pages && openGame == open) closed()
    }

    private fun closed() {
        openGame = null
        prefs.edit().remove("launched").remove("launchedAt").apply()
    }

    private fun readLaunched(): OpenGame? {
        val parts = prefs.getString("launched", null)?.split('\n', limit = 3) ?: return null
        if (parts.size != 3 || !sameStart(context, prefs)) return null
        return OpenGame(id = parts[2], packageName = parts[1])
    }

    private fun bootCount() = bootCount(context)

    fun markPlayed(item: LibraryItem) {
        recent = (listOf(item.id) + (recent - item.id)).take(MAX_RECENT)
        prefs.edit().putString("recent", recent.joinToString("\n")).apply()
    }

    private fun LibraryItem.belongsTo(folder: String) = uri?.startsWith("$folder/") == true

    private fun keepAccess(uri: Uri) =
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)

    private fun <T> readable(read: () -> T): T? = try {
        read()
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    } catch (e: IllegalArgumentException) { // provider: missing document
        null
    } catch (e: IllegalStateException) {
        null
    }

    private fun entries(prefix: String): Map<String, String> = prefs.all
        .filter { it.key.startsWith(prefix) && it.value is String }
        .map { it.key.removePrefix(prefix) to it.value as String }.toMap()

    private fun overrides(): Map<String, Boolean> = prefs.all
        .filter { it.key.startsWith("game:") && it.value is Boolean }
        .map { it.key.removePrefix("game:") to it.value as Boolean }.toMap()

    private fun readCache(): List<LibraryItem> = try {
        val array = JSONArray(cache.readText())
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            LibraryItem(
                id = o.getString("uri"), title = RomFiles.tidy(o.getString("title")), isGame = true,
                system = o.getString("system"), uri = o.getString("uri"),
                cover = if (o.has("cover")) o.getString("cover") else null,
                panorama = if (o.has("panorama")) o.getString("panorama") else null,
            )
        }
    } catch (e: IOException) {
        emptyList() // first run
    } catch (e: JSONException) {
        emptyList() // damaged cache: "Atualizar biblioteca" rebuilds it
    }

    private fun writeCache(items: List<LibraryItem>) {
        val array = JSONArray()
        items.forEach {
            array.put(
                JSONObject().put("uri", it.uri).put("title", it.title)
                    .put("system", it.system).putOpt("cover", it.cover).putOpt("panorama", it.panorama),
            )
        }
        val temp = File(cache.path + ".tmp")
        temp.writeText(array.toString())
        Files.move(temp.toPath(), cache.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    companion object {
        private const val IN_FRONT = "inFront"

        /** Whether the launcher, and not something opened from it, was the last thing on screen. */
        fun wasInFront(context: Context) = context.getSharedPreferences("library", Context.MODE_PRIVATE)
            .run { getBoolean(IN_FRONT, !contains("launched")) }

        /** What the lock screen calls the open game, without a [Library] of its own. */
        fun openTitle(context: Context): String? = context.getSharedPreferences("library", Context.MODE_PRIVATE)
            .run { getString("launchedTitle", null).takeIf { contains("launched") && sameStart(context, this) } }

        /**
         * Nothing survives a reboot. Android counts the new start only some time
         * after the first screens, so the hour it was opened has a say too.
         */
        private fun sameStart(context: Context, prefs: SharedPreferences): Boolean {
            val started = System.currentTimeMillis() - SystemClock.elapsedRealtime()
            return prefs.getString("launched", null)?.substringBefore('\n') == bootCount(context) &&
                prefs.getLong("launchedAt", Long.MAX_VALUE) >= started
        }

        private fun bootCount(context: Context): String =
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0).toString()

        private const val MAX_RECENT = 10
        private const val MAX_EXITS = 8
        private const val AT_ONCE = 4
        private const val CARDS_CHECKED = "shopCardsChecked"
        private const val RETRY_MS = 14L * 24 * 60 * 60 * 1000
    }
}
