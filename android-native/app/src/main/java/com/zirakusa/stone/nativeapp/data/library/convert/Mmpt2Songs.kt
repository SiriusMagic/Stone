package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.zirakusa.stone.core.LyricLine
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.motor.MotorNative
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Canciones `.mmpt2` de la carpeta de destino de Ajustes › Convertidor. Entran en la biblioteca y suenan con el
 * motor desde el propio archivo (no hace falta el original). La ficha (título, artista, álbum, duración, género,
 * letra) la lee Rust sin cargar la canción; la portada se guarda una vez en `files/mmpt2-covers`. Cada archivo se lee
 * una vez y se recuerda mientras no cambie de tamaño o fecha.
 */
class Mmpt2Songs(context: Context) {
    private val appContext = context.applicationContext
    private val cache = HashMap<String, Pair<Long, Song>>()

    /** Lo que Rust dice de un `.mmpt2`, sin reproducirlo. [lyrics]: (inicio en ms, texto); todo a 0 = sin tiempos. */
    data class Info(val title: String, val artist: String, val album: String, val durationMs: Long,
        val genre: String = "", val year: Int = 0, val lyrics: List<Pair<Long, String>> = emptyList(),
        val hasCover: Boolean = false, val sourceRead: Boolean = false) {
        /** Letra para la pantalla de letras: siempre el texto; con tiempos, también las líneas sincronizadas. */
        val plainLyrics: List<String> get() = lyrics.map { it.second }
        val syncedLyrics: List<LyricLine> get() =
            if (lyrics.any { it.first > 0 }) lyrics.map { LyricLine(it.first, it.second) } else emptyList()
    }

    private val covers = File(appContext.filesDir, "mmpt2-covers")

    /** Todas las canciones `.mmpt2` de [folder] (un árbol SAF), subcarpetas incluidas. Llamar fuera del hilo principal. */
    @Synchronized fun songs(folder: String): List<Song> {
        if (folder.isEmpty()) return emptyList()
        val root = runCatching { DocumentFile.fromTreeUri(appContext, folder.toUri()) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Song>()
        walk(root, "", out)
        return out
    }

    private fun walk(dir: DocumentFile, folderName: String, out: MutableList<Song>) {
        for (child in runCatching { dir.listFiles() }.getOrDefault(emptyArray())) {
            if (child.isDirectory) walk(child, child.name.orEmpty(), out)
            else if (child.isFile && child.name.orEmpty().endsWith(".mmpt2")) song(child, folderName)?.let(out::add)
        }
    }

    private fun song(file: DocumentFile, folder: String): Song? {
        val key = file.uri.toString()
        val signature = file.length() * 31 + file.lastModified()
        cache[key]?.takeIf { it.first == signature }?.let { return it.second }
        val song = readFile(file.uri, file.name.orEmpty(), folder, file.length(), file.lastModified()) ?: return null
        cache[key] = signature to song
        return song
    }

    /** Una canción `.mmpt2` desde su dirección (sin caché): null si Rust no la reconoce. Lo usa el escáner de carpetas. */
    fun readFile(uri: Uri, name: String, folder: String, size: Long, modified: Long): Song? {
        val info = info(uri) ?: return null
        return Song(
            uri = uri.toString(),
            title = info.title.ifBlank { Mmpt2Naming.displayTitleOf(name) },
            artist = info.artist,
            album = info.album,
            folder = folder,
            durationMs = info.durationMs,
            size = size,
            modifiedMs = modified,
            lyrics = info.plainLyrics,
            syncedLyrics = info.syncedLyrics,
            artworkUri = if (info.hasCover) cover(uri, size, modified) else "",
            genre = info.genre,
        )
    }

    /** Lo que Rust dice del `.mmpt2` en [uri], o null si no es uno válido. También lo usa el convertidor. */
    fun info(uri: Uri): Info? {
        val fd = runCatching { appContext.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()?.detachFd()
            ?: return null
        return runCatching { parseInfo(JSONObject(MotorNative.mmpt2Info(fd))) }.getOrNull()
    }

    /**
     * Portada guardada como archivo propio (`file://…`), para que la pinten la lista y el reproductor sin abrir el
     * `.mmpt2` cada vez. El nombre cambia con el tamaño y la fecha, así que un archivo nuevo saca su portada nueva.
     */
    private fun cover(uri: Uri, size: Long, modified: Long): String {
        val key = MessageDigest.getInstance("SHA-256").digest("$uri|$size|$modified".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)
        val file = File(covers, "$key.img")
        if (file.length() > 0) return Uri.fromFile(file).toString()
        val fd = runCatching { appContext.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()?.detachFd()
            ?: return ""
        val bytes = runCatching { MotorNative.mmpt2Cover(fd) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return ""
        return runCatching {
            covers.mkdirs()
            val part = File(covers, "$key.part")
            part.writeBytes(bytes)
            check(part.renameTo(file))
            Uri.fromFile(file).toString()
        }.getOrDefault("")
    }

    companion object {
        /** `{"ok":true,…}` → ficha; `{"ok":false}` o basura → null (el archivo no entra en la biblioteca). */
        fun parseInfo(json: JSONObject): Info? {
            if (!json.optBoolean("ok")) return null
            val tags = json.optJSONObject("tags")
            val lines = json.optJSONArray("lyrics")
            val lyrics = if (lines == null) emptyList() else List(lines.length()) { i ->
                val line = lines.optJSONObject(i)
                (line?.optLong("ms") ?: 0L) to line?.optString("text").orEmpty()
            }
            return Info(json.optString("title"), json.optString("artist"), json.optString("album"),
                json.optLong("durationMs"), genre = tags?.optString("GENRE").orEmpty(), year = json.optInt("year"),
                lyrics = lyrics, hasCover = json.optBoolean("hasCover"), sourceRead = json.optBoolean("sourceRead"))
        }
    }
}
