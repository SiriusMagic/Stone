package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.core.LyricsParser
import com.zirakusa.stone.core.Recordings
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException

/**
 * Uses Stone's selected SAF folder; never broadens access to the whole phone. Solo entra lo que
 * [LibraryFormats] lee: la ficha de los `.mmpt2` y `.mmpt5` la da el motor y la de los demás, Android ([MediaInfo]).
 */
class FolderScanner(private val context: Context) {
    private val mmpt2 = Mmpt2Songs(context)
    private val media = MediaInfo(context)

    suspend fun scan(tree: Uri, previous: List<Song>): List<Song> {
        val known = previous.associateBy { it.uri }
        val result = linkedMapOf<String, Song>()
        val pending = ArrayDeque<Pair<String, String>>()
        pending.add(DocumentsContract.getTreeDocumentId(tree) to "Stone")
        val visited = mutableSetOf<String>()
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (parent, folder) = pending.removeFirst()
            if (!visited.add(parent)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            val cursor = context.contentResolver.query(children, projection, null, null, null)
                ?: throw IOException("Folder provider returned no cursor")
            cursor.use {
                data class Entry(val id: String, val name: String, val mime: String, val size: Long,
                    val modified: Long)
                val entries = mutableListOf<Entry>()
                while (it.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    entries += Entry(it.getString(0), it.getString(1).orEmpty(), it.getString(2),
                        it.getLong(3), it.getLong(4))
                }
                val sidecars = entries.filter { entry ->
                    entry.name.substringAfterLast('.', "").lowercase() in setOf("lrc", "txt")
                }.associateBy { entry -> entry.name.substringBeforeLast('.').lowercase() }
                entries.forEach { entry ->
                    currentCoroutineContext().ensureActive()
                    if (entry.mime == Document.MIME_TYPE_DIR) {
                        pending.add(entry.id to entry.name)
                        return@forEach
                    }
                    val kind = LibraryFormats.kindOf(entry.name) ?: return@forEach
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)
                    val size = entry.size
                    val modified = entry.modified
                    val cached = known[uri.toString()]
                    val video = kind == LibraryFormats.Kind.VIDEO
                    val read = when {
                        cached?.canReuse(size, modified) == true -> cached
                        !LibraryFormats.isOwn(entry.name) -> media.readFile(uri, entry.name, kind, folder, size, modified)
                        !video -> mmpt2.readFile(uri, entry.name, folder, size, modified)
                        // Un `.mmpt5` lleva la misma ficha que un `.mmpt2` (título, duración, portada): la lee Rust.
                        else -> (mmpt2.readFile(uri, entry.name, folder, size, modified) ?: Song(uri.toString(), entry.name.substringBeforeLast('.'), "", "", folder,
                            durationMs = 0, size = size, modifiedMs = modified)).copy(isVideo = true)
                    } ?: return@forEach
                    // The document id usually holds the path («primary:Recordings/…»): recorders' folders are hidden.
                    var song = read.copy(fileName = entry.name,
                        recording = !video && Recordings.matches("$folder/${entry.id}", entry.name))
                    sidecars[entry.name.substringBeforeLast('.').lowercase()]?.takeIf { !song.isVideo }?.let { lyric ->
                        val lyricUri = DocumentsContract.buildDocumentUriUsingTree(tree, lyric.id)
                        // Una letra ilegible no debe dejar fuera la carpeta entera.
                        val value = runCatching { context.contentResolver.openInputStream(lyricUri)?.bufferedReader()
                            ?.use { source -> source.readText() } }.getOrNull().orEmpty()
                        val parsed = LyricsParser.parse(value)
                        if (parsed.plain.isNotEmpty()) song = song.copy(lyrics = parsed.plain,
                            syncedLyrics = parsed.synced)
                    }
                    result[uri.toString()] = song
                }
            }
        }
        return result.values.sortedBy { it.title.lowercase() }
    }
}
