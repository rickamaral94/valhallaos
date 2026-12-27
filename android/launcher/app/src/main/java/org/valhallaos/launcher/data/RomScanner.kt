package org.valhallaos.launcher.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.valhallaos.launcher.model.LibraryItem
import java.io.IOException

/**
 * Lists ROMs inside folders the user granted through the system picker. No
 * storage permission: the launcher sees those folders and nothing else.
 */
class RomScanner(private val resolver: ContentResolver) {

    private data class Entry(val id: String, val name: String, val isFolder: Boolean)

    /** Games under [tree], which holds one folder per console (or is one). */
    fun scan(tree: Uri, art: Map<String, Map<String, Uri>> = emptyMap()): List<LibraryItem> {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val out = mutableListOf<LibraryItem>()
        val itself = RomSystems.forFolder(rootId.substringAfterLast('/').substringAfterLast(':'))
        if (itself != null) {
            scanSystem(tree, rootId, itself, art, out)
        } else {
            children(tree, rootId).filter { it.isFolder }.forEach { folder ->
                RomSystems.forFolder(folder.name)?.let { scanSystem(tree, folder.id, it, art, out) }
            }
        }
        return out
    }

    /** ES-DE's downloaded_media: system id → picture key → picture. */
    fun scanArt(tree: Uri): Map<String, Map<String, Uri>> {
        var folders = children(tree, DocumentsContract.getTreeDocumentId(tree))
        folders.firstOrNull { it.isFolder && it.name == "downloaded_media" }?.let { folders = children(tree, it.id) }
        val result = mutableMapOf<String, MutableMap<String, Uri>>()
        folders.filter { it.isFolder }.forEach { folder ->
            val system = RomSystems.forFolder(folder.name) ?: return@forEach
            collectArt(tree, children(tree, folder.id), result.getOrPut(system.id) { mutableMapOf() })
        }
        return result
    }

    private fun scanSystem(
        tree: Uri,
        folderId: String,
        system: RomSystem,
        art: Map<String, Map<String, Uri>>,
        out: MutableList<LibraryItem>,
    ) {
        val top = children(tree, folderId)
        val pictures = mutableMapOf<String, Uri>()
        collectArt(tree, top, pictures)
        art[system.id]?.forEach { (key, uri) -> pictures.putIfAbsent(key, uri) }
        addGames(tree, top, system, pictures, depth = 0, out)
    }

    private fun addGames(
        tree: Uri,
        entries: List<Entry>,
        system: RomSystem,
        pictures: Map<String, Uri>,
        depth: Int,
        out: MutableList<LibraryItem>,
    ) {
        val games = RomFiles.games(entries.filter { !it.isFolder }.map { it.name }, system).toSet()
        entries.filter { !it.isFolder && it.name in games }.forEach { file ->
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, file.id).toString()
            out += LibraryItem(
                id = uri,
                title = RomFiles.title(file.name),
                isGame = true,
                system = system.id,
                uri = uri,
                cover = pictures[RomFiles.artKey(file.name)]?.toString(),
                panorama = pictures[PANORAMA + RomFiles.artKey(file.name)]?.toString(),
            )
        }
        if (depth >= MAX_DEPTH) return
        entries.filter { it.isFolder && !it.name.startsWith(".") }.forEach { folder ->
            val name = folder.name.lowercase()
            if (name in RomFiles.skippedFolders || artRank(folder) >= 0) return@forEach
            addGames(tree, children(tree, folder.id), system, pictures, depth + 1, out)
        }
    }

    private val mediaFolders = RomFiles.artFolders + RomFiles.panoramaFolders

    private fun artRank(folder: Entry) =
        mediaFolders.indexOf(folder.name.lowercase().filter { it.isLetterOrDigit() })

    /** First picture wins, so real covers beat mixed images. */
    private fun collectArt(tree: Uri, entries: List<Entry>, into: MutableMap<String, Uri>) {
        entries.filter { it.isFolder && artRank(it) >= 0 }.sortedBy { artRank(it) }.forEach { folder ->
            val prefix = if (artRank(folder) >= RomFiles.artFolders.size) PANORAMA else ""
            val inside = children(tree, folder.id)
            inside.filter { !it.isFolder && RomFiles.isImage(it.name) }.forEach {
                into.putIfAbsent(prefix + RomFiles.artKey(it.name), DocumentsContract.buildDocumentUriUsingTree(tree, it.id))
            }
            collectArt(tree, inside, into)
        }
    }

    /** Throws when the folder is gone (SD card removed, permission revoked). */
    private fun children(tree: Uri, folderId: String): List<Entry> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folderId)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val cursor = resolver.query(uri, columns, null, null, null) ?: throw IOException("sem resposta: $uri")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(Entry(it.getString(0), it.getString(1) ?: continue, it.getString(2) == Document.MIME_TYPE_DIR))
                }
            }
        }
    }

    private companion object {
        // NUL cannot occur in a filename, so a cover cannot shadow a panorama.
        const val PANORAMA = "wide\u0000"
        const val MAX_DEPTH = 2 // console/letter/game folder
    }
}
