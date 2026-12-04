package com.zirakusa.stone.core

import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.ln
import kotlin.random.Random

/**
 * What to play when an assistant asks: «reproduce música» (everything, shuffled), «pon música de Soda Stereo» (what
 * matches, accents ignored, the artist first) and «mis recomendaciones del día» (a mix that stays the same all day and
 * changes the next one). Songs only, never videos. Pure; unit tested.
 */
object VoicePlay {
    const val DAILY = 30

    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    fun shuffled(songs: List<Song>, seed: Long): List<Song> = songs.filter { !it.isVideo }.shuffled(Random(seed))

    /** What matches [query]: the artist first, then title, album and genre. Empty when nothing matches. */
    fun search(songs: List<Song>, query: String, seed: Long = 0): List<Song> {
        val q = plain(query)
        if (q.isEmpty()) return shuffled(songs, seed)
        val audio = songs.filter { !it.isVideo }
        fun rank(s: Song) = when {
            plain(s.artist) == q -> 0
            plain(s.artist).contains(q) -> 1
            plain(s.title).contains(q) -> 2
            plain(s.album).contains(q) -> 3
            plain(s.genre).contains(q) -> 4
            else -> 9
        }
        return audio.map { it to rank(it) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first }
    }

    /** «Pon New Americana»: which song a title names. */
    sealed interface Pick {
        data class Found(val song: Song) : Pick
        /** Several songs fit equally well: the person chooses (up to [MAX_CHOICES]). */
        data class Ambiguous(val matches: List<Song>) : Pick
        data object NotFound : Pick
    }

    const val MAX_CHOICES = 5

    /**
     * The song a title names, accents, case and punctuation ignored, songs before videos: [id] when given (a choice
     * after [Pick.Ambiguous]), else the exact title, else the titles that start with it, else those that contain it.
     * At the first level with matches: one song, or the same title by one artist only, plays; otherwise the person
     * chooses. Nothing in title: the artist, played from their first song.
     */
    fun byTitle(songs: List<Song>, title: String, id: String? = null): Pick {
        if (!id.isNullOrBlank()) return songs.firstOrNull { it.id == id }?.let { Pick.Found(it) } ?: Pick.NotFound
        fun key(s: String) = plain(s).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val q = key(title)
        if (q.isEmpty()) return Pick.NotFound
        val ordered = songs.sortedBy { it.isVideo }
        val levels = listOf<(String) -> Boolean>({ it == q }, { it.startsWith(q) }, { it.contains(q) })
        for (fits in levels) {
            val found = ordered.filter { fits(key(it.title)) }
            if (found.isEmpty()) continue
            val audio = found.filter { !it.isVideo }.ifEmpty { found }
            val oneSong = audio.distinctBy { key(it.title) to key(it.artist) }.size == 1
            return if (oneSong) Pick.Found(audio.first()) else Pick.Ambiguous(audio.distinctBy { key(it.title) to key(it.artist) }.take(MAX_CHOICES))
        }
        return ordered.firstOrNull { !it.isVideo && key(it.artist) == q }?.let { Pick.Found(it) } ?: Pick.NotFound
    }

    /**
     * «Recomendaciones del día»: favourites and the most played weigh more, plus a pinch of chance seeded by the date so
     * forgotten songs come back; the same [day] gives the same mix, in a mixed order.
     */
    fun daily(songs: List<Song>, playCounts: Map<String, Int>, favorites: Set<String>, day: LocalDate, size: Int = DAILY): List<Song> {
        val seed = day.toEpochDay()
        val luck = Random(seed)
        val scored = songs.filter { !it.isVideo }.map { s ->
            s to ((if (s.id in favorites) 2.0 else 0.0) + ln(1.0 + (playCounts[s.id] ?: 0)) * .8 + luck.nextDouble() * 1.8)
        }
        return scored.sortedByDescending { it.second }.take(size).map { it.first }.shuffled(Random(seed * 31 + 7))
    }
}
