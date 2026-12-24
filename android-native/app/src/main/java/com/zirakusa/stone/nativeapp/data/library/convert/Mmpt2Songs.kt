package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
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
        val genre: String = "", val language: String = "", val date: String = "", val year: Int = 0,
        /** Etiquetas técnicas y de origen del archivo (códec, fps, canales, cámara, capítulos…), tal como las escribió Rust. */
        val tags: Map<String, String> = emptyMap(), val lyrics: List<Pair<Long, String>> = emptyList(),
        val hasCover: Boolean = false, val sourceRead: Boolean = false) {
        /** Letra para la pantalla de letras: siempre el texto; con tiempos, también las líneas sincronizadas. */
        val plainLyrics: List<String> get() = lyrics.map { it.second }
        val syncedLyrics: List<LyricLine> get() =
            if (lyrics.any { it.first > 0 }) lyrics.map { LyricLine(it.first, it.second) } else emptyList()
    }

    private val covers = File(appContext.filesDir, "mmpt2-covers")

    /**
     * Todas las canciones `.mmpt2` de [folder] (un árbol SAF), subcarpetas incluidas, o null si la carpeta no se pudo
     * leer (así se conserva el índice anterior). Llamar fuera del hilo principal. [known]: las que ya se conocían (el
     * índice guardado); si un archivo no cambió de tamaño ni de fecha se reutiliza sin abrirlo. Cada carpeta se lee con
     * una sola consulta. [progress] recibe, cada [BATCH] canciones leídas de nuevo, lo hallado más lo aún no visitado.
     */
    @Synchronized fun songs(folder: String, known: Collection<Song> = emptyList(),
        progress: ((List<Song>) -> Unit)? = null): List<Song>? {
        if (folder.isEmpty()) return emptyList()
        known.forEach { song -> if (song.uri !in cache) cache[song.uri] = signature(song.size, song.modifiedMs) to song }
        val tree = folder.toUri()
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val walk = Walk(tree, known, progress)
        if (!walk.dir(rootId, "", depth = 0)) return null
        return walk.out
    }

    private inner class Walk(val tree: Uri, val known: Collection<Song>, val progress: ((List<Song>) -> Unit)?) {
        val out = ArrayList<Song>()
        private var fresh = 0

        /** Lee una carpeta; false si Android no dejó leerla. */
        fun dir(dirId: String, folderName: String, depth: Int): Boolean {
            if (depth > MAX_DEPTH) return true
            val entries = children(tree, dirId) ?: return false
            for (entry in entries) {
                if (entry.mime == Document.MIME_TYPE_DIR) dir(entry.id, entry.name, depth + 1)
                else if (entry.name.endsWith(".mmpt2")) {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id)
                    val wasKnown = cache[uri.toString()]?.first == signature(entry.size, entry.modified)
                    song(uri, entry, folderName)?.let(out::add)
                    if (!wasKnown && ++fresh % BATCH == 0) progress?.invoke(partial())
                }
            }
            return true
        }

        private fun partial(): List<Song> {
            val seen = out.mapTo(HashSet()) { it.uri }
            return out + known.filterNot { it.uri in seen }
        }
    }

    private fun children(tree: Uri, dirId: String): List<Entry>? = runCatching {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        val entries = ArrayList<Entry>()
        appContext.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId), columns,
            null, null, null)!!.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                entries += Entry(id, c.getString(1).orEmpty(), c.getString(2).orEmpty(),
                    if (c.isNull(3)) 0L else c.getLong(3), if (c.isNull(4)) 0L else c.getLong(4))
            }
        }
        entries
    }.getOrNull()

    private class Entry(val id: String, val name: String, val mime: String, val size: Long, val modified: Long)

    private fun signature(size: Long, modified: Long) = size * 31 + modified

    private fun song(uri: Uri, entry: Entry, folder: String): Song? {
        val key = uri.toString()
        val signature = signature(entry.size, entry.modified)
        cache[key]?.takeIf { it.first == signature }?.let { return it.second }
        val song = readFile(uri, entry.name, folder, entry.size, entry.modified) ?: return null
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
            language = info.language,
            fileName = name,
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
        /** Carpetas dentro de carpetas que se recorren como mucho (evita bucles raros del proveedor). */
        private const val MAX_DEPTH = 12
        /** Cada cuántas canciones nuevas se guarda el avance (si se cierra Stone a medias, no se pierde). */
        const val BATCH = 20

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
                json.optLong("durationMs"), genre = tags?.optString("GENRE").orEmpty(),
                language = tags?.optString("LANGUAGE").orEmpty(), date = tags?.optString("DATE").orEmpty(),
                year = json.optInt("year"),
                tags = tags?.keys()?.asSequence()?.associateWith { tags.optString(it) }.orEmpty(),
                lyrics = lyrics, hasCover = json.optBoolean("hasCover"), sourceRead = json.optBoolean("sourceRead"))
        }
    }
}
