package com.zirakusa.stone.nativeapp.playback.audio

import android.content.Context
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs

data class AudioAnalysis(val genre: String?, val bitrate: String?, val durationMs: Long)

/** Género y duración de una canción, desde la ficha de su `.mmpt2` (la lee el motor; no se carga el audio). */
class AudioGenreAnalyzer(private val context: Context) {
    fun analyze(uri: String): AudioAnalysis = Mmpt2Songs(context).info(uri.toUri())
        ?.let { AudioAnalysis(normalize(it.genre.trim().ifEmpty { null }), null, it.durationMs) }
        ?: AudioAnalysis(null, null, 0)

    /** The genre tag exactly as the file has it (null when empty or unreadable). */
    fun rawGenre(uri: String): String? = Mmpt2Songs(context).info(uri.toUri())?.genre?.trim()?.takeIf { it.isNotEmpty() }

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
