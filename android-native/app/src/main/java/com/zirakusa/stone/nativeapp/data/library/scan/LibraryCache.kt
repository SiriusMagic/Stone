package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.util.AtomicFile
import com.zirakusa.stone.core.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Disposable index only; user playlists and preferences must never live here. [VERSION] 2: solo `.mmpt2`/`.mmpt5`;
 * los índices anteriores (con MP3 o `.mpt4`) se descartan y el siguiente escaneo los rehace.
 */
class LibraryCache(context: Context) {
    companion object { const val VERSION = 2 }
    private val cacheDirectory = File(context.filesDir, "library-indices").apply { mkdirs() }
    private val legacyFile = AtomicFile(File(context.filesDir, "library-index.json"))

    private fun file(tree: String): AtomicFile {
        val key = MessageDigest.getInstance("SHA-256").digest(tree.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return AtomicFile(File(cacheDirectory, "$key.json"))
    }

    fun read(tree: String): List<Song> = read(file(tree), tree)
        .ifEmpty { read(legacyFile, tree) }

    private fun read(file: AtomicFile, tree: String): List<Song> = runCatching {
        val root = JSONObject(file.openRead().bufferedReader().use { it.readText() })
        if (root.optString("tree") != tree || root.optInt("version") < VERSION) return emptyList()
        val songs = root.getJSONArray("songs")
        List(songs.length()) { index ->
            val item = songs.getJSONObject(index)
            Song(item.getString("uri"), item.getString("title"), item.getString("artist"),
                item.getString("album"), item.getString("folder"), item.getLong("duration"),
                item.getLong("size"), item.getLong("modified"),
                item.optJSONArray("lyrics")?.let { values -> List(values.length()) { values.getString(it) } }
                    ?: emptyList(),
                item.optJSONArray("syncedLyrics")?.let { values -> List(values.length()) {
                    SongJson.line(values.getJSONObject(it))
                } } ?: emptyList(), item.optBoolean("isVideo", false))
                .copy(artworkUri = item.optString("artworkUri", ""), genre = item.optString("genre", ""),
                    language = item.optString("language", ""))
        }
    }.getOrDefault(emptyList())

    fun write(tree: String, songs: List<Song>) {
        val entries = JSONArray()
        songs.forEach { song ->
            entries.put(JSONObject().put("uri", song.uri).put("title", song.title)
                .put("artist", song.artist).put("album", song.album).put("folder", song.folder)
                .put("duration", song.durationMs).put("size", song.size).put("modified", song.modifiedMs)
                .put("isVideo", song.isVideo)
                .put("artworkUri", song.artworkUri).put("genre", song.genre).put("language", song.language)
                .put("lyrics", JSONArray(song.lyrics)).put("syncedLyrics", JSONArray().apply {
                    song.syncedLyrics.forEach { line -> put(SongJson.lineJson(line)) }
                }))
        }
        val bytes = JSONObject().put("tree", tree).put("version", VERSION).put("songs", entries).toString().toByteArray()
        val file = file(tree)
        val stream = file.startWrite()
        try { stream.write(bytes); file.finishWrite(stream) }
        catch (error: Exception) { file.failWrite(stream); throw error }
    }
}
