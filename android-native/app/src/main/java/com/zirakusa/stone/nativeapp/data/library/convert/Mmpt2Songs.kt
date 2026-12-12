package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.motor.MotorNative
import org.json.JSONObject

/**
 * Canciones `.mmpt2` de la carpeta de destino de Ajustes › Convertidor. Entran en la biblioteca y suenan con el
 * motor desde el propio archivo (no hace falta el original). La ficha (título, artista, álbum, duración) la lee
 * Rust sin cargar la canción; cada archivo se lee una vez y se recuerda mientras no cambie de tamaño o fecha.
 */
class Mmpt2Songs(context: Context) {
    private val appContext = context.applicationContext
    private val cache = HashMap<String, Pair<Long, Song>>()

    /** Lo que Rust dice de un `.mmpt2`, sin reproducirlo. */
    data class Info(val title: String, val artist: String, val album: String, val durationMs: Long)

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
        val info = info(file.uri) ?: return null
        val song = Song(
            uri = key,
            title = info.title.ifBlank { Mmpt2Naming.titleOf(file.name.orEmpty()) },
            artist = info.artist,
            album = info.album,
            folder = folder,
            durationMs = info.durationMs,
            size = file.length(),
            modifiedMs = file.lastModified(),
        )
        cache[key] = signature to song
        return song
    }

    private fun info(uri: Uri): Info? {
        val fd = runCatching { appContext.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()?.detachFd()
            ?: return null
        return runCatching { parseInfo(JSONObject(MotorNative.mmpt2Info(fd))) }.getOrNull()
    }

    companion object {
        /** `{"ok":true,…}` → ficha; `{"ok":false}` o basura → null (el archivo no entra en la biblioteca). */
        fun parseInfo(json: JSONObject): Info? =
            if (!json.optBoolean("ok")) null
            else Info(json.optString("title"), json.optString("artist"), json.optString("album"), json.optLong("durationMs"))
    }
}
