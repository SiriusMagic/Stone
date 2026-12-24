package com.zirakusa.stone.nativeapp.data.library.tags

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.images.AndroidArtwork
import java.io.File
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Etiquetas, portada y letra de MP3, M4A, FLAC y OGG con jaudiotagger (LGPL 2.1, sin modificar; no lleva códecs: copia
 * el audio byte a byte, sin decodificarlo). Trabaja siempre sobre una copia privada; quien llama ([AudioTagEditor])
 * sustituye el original por el camino seguro de [SafeFileReplace].
 */
internal object ForeignTags {
    /** WAV, AAC suelto, Opus y los videos no se ofrecen: la biblioteca no los reescribe con garantías. */
    private val EXTENSIONS = setOf("mp3", "m4a", "flac", "ogg")
    private val KEYS: List<Pair<FieldKey, (AudioTags) -> String>> = listOf(FieldKey.TITLE to { it.title },
        FieldKey.ARTIST to { it.artist }, FieldKey.ALBUM to { it.album }, FieldKey.GENRE to { it.genre },
        FieldKey.LANGUAGE to { it.language })

    init {
        TagOptionSingleton.getInstance().isAndroid = true
        Logger.getLogger("org.jaudiotagger").level = Level.OFF
    }

    fun supports(extension: String) = extension.lowercase() in EXTENSIONS

    fun read(file: File): AudioTags = AudioFileIO.read(file).tag?.let { tag ->
        AudioTags(tag.text(FieldKey.TITLE), tag.text(FieldKey.ARTIST), tag.text(FieldKey.ALBUM), tag.text(FieldKey.GENRE),
            tag.text(FieldKey.LANGUAGE))
    } ?: AudioTags()

    fun lyrics(file: File): String = AudioFileIO.read(file).tag?.text(FieldKey.LYRICS).orEmpty()
        .replace("\r\n", "\n").replace('\r', '\n')

    fun cover(file: File): ByteArray? = AudioFileIO.read(file).tag?.firstArtwork?.binaryData

    /** Escribe [tags] en [file]. Solo toca los campos que cambian, así lo que la persona no editó queda idéntico. */
    fun write(file: File, tags: AudioTags) {
        val audio = AudioFileIO.read(file)
        val length = audio.audioHeader.trackLength
        val tag = audio.tagOrCreateAndSetDefault
        if (!tags.lyricsOnly) {
            KEYS.forEach { (key, field) ->
                val value = clean(field(tags))
                if (value != tag.text(key)) tag.put(key, value)
            }
            if (tags.cover != null || tags.removeCover) tag.deleteArtworkField()
            tags.cover?.let { tag.setField(Cover(it)) }
        }
        tags.lyrics?.let { tag.put(FieldKey.LYRICS, it.trim()) }
        audio.commit()
        // Antes de tocar el original: la copia escrita se vuelve a leer y dura lo mismo.
        val written = AudioFileIO.read(file)
        check(written.audioHeader.trackLength == length && (tags.lyricsOnly || written.tag.text(FieldKey.TITLE) == clean(tags.title))) {
            "No se pudo comprobar la copia editada"
        }
    }

    private fun Tag.text(key: FieldKey) = runCatching { getFirst(key) }.getOrNull().orEmpty().trim()
    private fun Tag.put(key: FieldKey, value: String) { if (value.isEmpty()) deleteField(key) else setField(key, value) }
    private fun clean(value: String) = value.filterNot { it.isISOControl() }.trim()

    /**
     * Portada delantera. FLAC y OGG guardan el tamaño de la imagen, que la versión Android de jaudiotagger no sabe
     * medir (lanza un error): lo mide aquí Android, sin decodificar la imagen.
     */
    private class Cover(bytes: ByteArray) : AndroidArtwork() {
        init {
            binaryData = bytes; pictureType = 3
            mimeType = if (bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"
        }
        override fun setImageFromData(): Boolean {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(binaryData, 0, binaryData.size, bounds)
            width = bounds.outWidth.coerceAtLeast(0); height = bounds.outHeight.coerceAtLeast(0)
            return true
        }
    }
}
