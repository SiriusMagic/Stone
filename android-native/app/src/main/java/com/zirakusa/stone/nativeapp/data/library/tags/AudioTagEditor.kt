package com.zirakusa.stone.nativeapp.data.library.tags

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import com.zirakusa.stone.nativeapp.data.library.lyrics.EmbeddedLyricsReader
import com.zirakusa.stone.nativeapp.motor.MotorNative
import org.json.JSONObject
import java.io.File

data class AudioTags(val title: String = "", val artist: String = "", val album: String = "",
    val genre: String = "",
    /** Idioma de la canción (etiqueta LANGUAGE: «spa», «eng»…); vacío lo quita. */
    val language: String = "",
    /** New front cover (JPEG/PNG bytes) or null to keep the current one. */
    val cover: ByteArray? = null,
    val removeCover: Boolean = false,
    /** Lyrics to save (LRC timestamps are kept): null keeps what the file has, blank removes them. */
    val lyrics: String? = null,
    /** Only [lyrics] change; title, artist, album, genre and cover stay exactly as they are. */
    val lyricsOnly: Boolean = false)

/**
 * Edita la ficha de una canción (título, artista, álbum, género, portada, letra) sin tocar el audio: la de un `.mmpt2`,
 * el motor (`MotorNative.mmpt2Retag`); la de MP3, M4A, FLAC y OGG, [ForeignTags].
 * El archivo nuevo se escribe aparte y solo cuando está entero sustituye al anterior, por el camino seguro de
 * [SafeFileReplace] (copia de seguridad, marca de pendiente, escritura verificada): nunca queda a medias.
 */
class AudioTagEditor(private val context: Context) {
    fun supports(value: String) = isOwn(value) || ForeignTags.supports(MediaFileIo.extension(context, value))

    fun isOwn(value: String) = MediaFileIo.extension(context, value) == "mmpt2"

    fun read(value: String): AudioTags {
        if (!isOwn(value)) return withCopy(value, ForeignTags::read)
        val info = Mmpt2Songs(context).info(value.toUri()) ?: error("No es un .mmpt2 válido")
        return AudioTags(info.title, info.artist, info.album, info.genre, info.language)
    }

    fun write(value: String, tags: AudioTags) {
        check(supports(value)) { context.getString(com.zirakusa.stone.nativeapp.R.string.tags_format_unsupported) }
        if (!isOwn(value)) {
            withCopy(value) { file -> ForeignTags.write(file, tags); MediaFileIo.replaceWith(context, value.toUri(), file) }
            MediaFileIo.rescan(context, value)
            return
        }
        val change = JSONObject()
        if (!tags.lyricsOnly) {
            change.put("title", tags.title).put("artist", tags.artist).put("album", tags.album).put("genre", tags.genre).put("language", tags.language)
            if (tags.removeCover && tags.cover == null) change.put("removeCover", true)
        }
        tags.lyrics?.let { change.put("lyrics", it) }
        val cover = if (tags.lyricsOnly) null else tags.cover
        val uri = value.toUri()
        val resolver = context.contentResolver
        clearLeftovers(context)
        val temp = File.createTempFile("stone-tags-", ".mmpt2", File(context.cacheDir, LEFTOVERS).apply { mkdirs() })
        try {
            val inFd = resolver.openFileDescriptor(uri, "r")?.detachFd() ?: error("No se pudo abrir el archivo")
            val outFd = ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_TRUNCATE).detachFd()
            val result = JSONObject(MotorNative.mmpt2Retag(inFd, outFd, change.toString(), cover))
            check(result.optBoolean("ok")) { result.optString("error", "No se pudo editar el archivo") }
            MediaFileIo.replaceWith(context, uri, temp)
        } finally { temp.delete() }
        MediaFileIo.rescan(context, value)
    }

    /** Portada que lleva el archivo, o null. */
    fun cover(value: String): ByteArray? = if (!isOwn(value)) withCopy(value, ForeignTags::cover)
        else context.contentResolver.openFileDescriptor(value.toUri(), "r")?.detachFd()?.let(MotorNative::mmpt2Cover)

    /** Letra que lleva el archivo (LRC si tiene tiempos), o vacía. */
    fun lyrics(value: String): String = if (!isOwn(value)) withCopy(value, ForeignTags::lyrics)
        else EmbeddedLyricsReader(context).read(value.toUri())

    /** Copia privada de [value] para leerla o editarla; se borra siempre al terminar. */
    private fun <T> withCopy(value: String, block: (File) -> T): T {
        clearLeftovers(context)
        val copy = File.createTempFile("stone-tags-", ".${MediaFileIo.extension(context, value)}", File(context.cacheDir, LEFTOVERS).apply { mkdirs() })
        try {
            MediaFileIo.open(context, value.toUri()).use { input -> copy.outputStream().use(input::copyTo) }
            return block(copy)
        } finally { copy.delete() }
    }

    /** Saves [lyrics] (LRC or plain text) inside the song file; blank removes them. */
    fun writeLyrics(value: String, lyrics: String) = write(value, AudioTags(lyrics = lyrics, lyricsOnly = true))

    companion object {
        /** Cache folder of the edited copies; what a save could not clean up stays here until [clearLeftovers]. */
        private const val LEFTOVERS = "tag-edit"
        private val leftoversLock = Any()
        @Volatile private var leftoversCleared = false

        /**
         * Copies left in the cache by a save the app could not finish (the original is safe: see [SafeFileReplace]).
         * Once per process, off the main thread, and always before the first edit or recovery of the process: every
         * [write] calls it before making its copy and waits here while it runs, so it never deletes a live copy.
         */
        fun clearLeftovers(context: Context) {
            if (leftoversCleared) return
            synchronized(leftoversLock) {
                if (!leftoversCleared) { File(context.cacheDir, LEFTOVERS).deleteRecursively(); leftoversCleared = true }
            }
        }
    }
}
