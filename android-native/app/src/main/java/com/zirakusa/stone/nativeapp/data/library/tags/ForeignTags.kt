package com.zirakusa.stone.nativeapp.data.library.tags

import com.zirakusa.stone.nativeapp.motor.TagsNative
import org.json.JSONObject
import java.io.File

/**
 * Etiquetas, portada y letra de MP3, M4A, FLAC, OGG, Opus, AAC y WAV: las lee y escribe el motor ([TagsNative]), que copia
 * el audio tal cual y solo toca los campos que cambian. Trabaja siempre sobre una copia privada; quien llama
 * ([AudioTagEditor]) sustituye el original por el camino seguro de [SafeFileReplace].
 */
internal object ForeignTags {
    /** Los videos no se ofrecen: habría que copiar y reescribir archivos enormes. */
    private val EXTENSIONS = setOf("mp3", "m4a", "flac", "ogg", "opus", "aac", "wav")

    fun supports(extension: String) = extension.lowercase() in EXTENSIONS

    private fun json(file: File) = JSONObject(TagsNative.read(file.path) ?: error("No se pudieron leer las etiquetas"))

    fun read(file: File): AudioTags = json(file).run {
        AudioTags(getString("title"), getString("artist"), getString("album"), getString("genre"), getString("language"))
    }

    fun lyrics(file: File): String = json(file).getString("lyrics").replace("\r\n", "\n").replace('\r', '\n')

    fun cover(file: File): ByteArray? = TagsNative.cover(file.path)

    /** Escribe [tags] en [file]; el motor lo vuelve a leer y comprueba que dura lo mismo antes de darlo por bueno. */
    fun write(file: File, tags: AudioTags) {
        val change = JSONObject()
        if (!tags.lyricsOnly) change.put("title", tags.title).put("artist", tags.artist).put("album", tags.album)
            .put("genre", tags.genre).put("language", tags.language).put("removeCover", tags.removeCover)
        tags.lyrics?.let { change.put("lyrics", it) }
        TagsNative.write(file.path, change.toString(), if (tags.lyricsOnly) null else tags.cover)?.let { error(it) }
    }
}
