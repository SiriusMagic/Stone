package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Naming

/**
 * Ficha de un archivo corriente (MP3, M4A, FLAC, MP4…) leída con las API de Android: título, artista, álbum, género,
 * duración y si tiene video. Solo las etiquetas, no el audio. Las de `.mmpt2`/`.mmpt5` las lee el motor.
 */
class MediaInfo(private val context: Context) {
    data class Info(val title: String = "", val artist: String = "", val album: String = "", val genre: String = "",
        val durationMs: Long = 0, val hasVideo: Boolean = false, val hasAudio: Boolean = false, val year: String = "")

    /** Null si Android no reconoce el archivo (formato que no conoce, dañado o vacío). */
    fun info(uri: Uri): Info? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            fun text(key: Int) = retriever.extractMetadata(key).orEmpty().trim()
            Info(
                title = text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = text(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                genre = text(MediaMetadataRetriever.METADATA_KEY_GENRE),
                durationMs = text(MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull() ?: 0L,
                hasVideo = text(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes",
                hasAudio = text(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
                year = text(MediaMetadataRetriever.METADATA_KEY_YEAR).ifEmpty { text(MediaMetadataRetriever.METADATA_KEY_DATE) },
            )
        } catch (_: RuntimeException) {
            null
        } finally {
            retriever.release()
        }
    }

    /**
     * Canción de un archivo; sin título, usa el nombre del archivo. Si Android no reconoce el archivo entra igual, con
     * su nombre: al tocarlo, Stone dice por qué no suena, en vez de esconderlo sin explicación.
     */
    fun readFile(uri: Uri, name: String, kind: LibraryFormats.Kind, folder: String, size: Long, modified: Long): Song {
        val info = info(uri)
        // Un MP4 o WebM sin imagen es una canción.
        val video = kind == LibraryFormats.Kind.VIDEO && (info == null || info.hasVideo || !info.hasAudio)
        return Song(
            uri = uri.toString(),
            title = info?.title.orEmpty().ifEmpty { Mmpt2Naming.displayTitleOf(name) },
            artist = info?.artist.orEmpty(),
            album = info?.album.orEmpty(),
            folder = folder,
            durationMs = info?.durationMs ?: 0,
            size = size,
            modifiedMs = modified,
            genre = info?.genre.orEmpty(),
            isVideo = video,
        )
    }
}
