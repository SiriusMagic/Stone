package com.zirakusa.stone.nativeapp.playback.audio

import android.content.Context
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import com.zirakusa.stone.nativeapp.data.library.scan.MediaInfo

data class AudioAnalysis(val genre: String?, val bitrate: String?, val durationMs: Long)

/** Género y duración de una canción, desde su ficha (la de un `.mmpt2`, el motor; las demás, Android). No se carga el audio. */
class AudioGenreAnalyzer(private val context: Context) {
    fun analyze(uri: String): AudioAnalysis = read(uri)
        ?.let { (genre, durationMs) -> AudioAnalysis(normalize(genre.trim().ifEmpty { null }), null, durationMs) }
        ?: AudioAnalysis(null, null, 0)

    private fun read(uri: String): Pair<String, Long>? = Mmpt2Songs(context).info(uri.toUri())?.let { it.genre to it.durationMs }
        ?: MediaInfo(context).info(uri.toUri())?.let { it.genre to it.durationMs }

    /** The genre tag exactly as the file has it (null when empty or unreadable). */
    fun rawGenre(uri: String): String? = read(uri)?.first?.trim()?.takeIf { it.isNotEmpty() }

    private fun normalize(value: String?): String? {
        val genre = value?.lowercase() ?: return null
        return when {
            "elect" in genre || "techno" in genre || "house" in genre -> "Electrónica"
            "rock" in genre || "metal" in genre -> "Rock"
            "hip" in genre || "rap" in genre -> "HipHop"
            "r&b" in genre || "rnb" in genre || "soul" in genre -> "R&B"
            "jazz" in genre -> "Jazz"
            "class" in genre || "orches" in genre -> "Clásico"
            "folk" in genre -> "Folk"
            "latin" in genre || "latino" in genre -> "Latín"
            "pop" in genre -> "Pop"
            "dance" in genre -> "Baile"
            else -> value
        }
    }
}
