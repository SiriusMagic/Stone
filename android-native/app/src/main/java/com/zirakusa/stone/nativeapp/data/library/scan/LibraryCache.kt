package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.util.AtomicFile
import com.zirakusa.stone.core.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Disposable index only; user playlists and preferences must never live here. Se leen también los índices de la
 * versión [OLDEST] (Stone 1.x, solo `.mmpt2`/`.mmpt5`): así la biblioteca se ve al instante tras actualizar. Los más
 * viejos se descartan y el siguiente escaneo los rehace.
 */
class LibraryCache(context: Context) {
    companion object { const val VERSION = 3; const val OLDEST = 2 }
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
        if (root.optString("tree") != tree || root.optInt("version") < OLDEST) return emptyList()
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
                    language = item.optString("language", ""), recording = item.optBoolean("recording", false),
                    fileName = item.optString("fileName", ""))
        }
    }.getOrDefault(emptyList())

    /** El índice de [tree] lo escribió una versión anterior: falta lo que ella no leía (MP3, FLAC, MP4…). */
    fun outdated(tree: String): Boolean = runCatching {
        // Se llama al abrir Stone: basta el principio del archivo («tree» y «version» van antes que las canciones).
        val start = file(tree).openRead().bufferedReader().use { r -> CharArray(8_192).let { String(it, 0, r.read(it).coerceAtLeast(0)) } }
        Regex("\"version\":(\\d+)").find(start)!!.groupValues[1].toInt() in OLDEST..<VERSION
    }.getOrDefault(false)

    fun write(tree: String, songs: List<Song>) {
        val entries = JSONArray()
        songs.forEach { song ->
            entries.put(JSONObject().put("uri", song.uri).put("title", song.title)
                .put("artist", song.artist).put("album", song.album).put("folder", song.folder)
                .put("duration", song.durationMs).put("size", song.size).put("modified", song.modifiedMs)
                .put("isVideo", song.isVideo)
                .put("recording", song.recording).put("fileName", song.fileName)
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
