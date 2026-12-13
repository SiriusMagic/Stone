package com.zirakusa.stone.nativeapp.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.zirakusa.stone.core.Language
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.components.LibrarySort
import java.text.Collator

@Composable internal fun rememberLibrarySongs(state: LibraryState, query: String,
    sort: LibrarySort, descending: Boolean): List<Song> =
    remember(state.songs, state.playCounts, query, sort, descending) {
        val collator = Collator.getInstance()
        val filtered = state.songs.filter { it.matches(query) }
        val ordered = when (sort) {
            LibrarySort.Duration -> filtered.sortedBy { it.durationMs }
            LibrarySort.Size -> filtered.sortedBy { it.size }
            LibrarySort.MostPlayed -> filtered.sortedWith(
                compareByDescending<Song> { state.playCounts[it.id] ?: 0 }.thenBy { it.title.lowercase() })
            LibrarySort.Language -> languageOrder(filtered, collator)
            LibrarySort.Lyrics -> filtered.sortedWith { first, second ->
                fun Song.hasLyrics() = com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsIndex.has(this)
                val order = second.hasLyrics().compareTo(first.hasLyrics())
                if (order != 0) order else collator.compare(first.title, second.title)
            }
            else -> filtered.sortedWith { a, b ->
                fun key(song: Song) = when (sort) {
                    LibrarySort.Artist -> song.artist
                    LibrarySort.Album -> song.album
                    else -> song.title
                }
                collator.compare(key(a), key(b))
            }
        }
        if (descending) ordered.reversed() else ordered
    }

/**
 * Ascending: songs with no language tag first, then each language (the one with most songs first), then tags that
 * are not recognised. Songs of one group are in title order. Descending is the reverse, as for «Letras».
 */
internal fun languageOrder(songs: List<Song>, collator: Collator): List<Song> {
    val counts = songs.mapNotNull { Language.code(it.language) }.groupingBy { it }.eachCount()
    fun rank(song: Song) = when {
        song.language.isBlank() -> 0
        Language.code(song.language) != null -> 1
        else -> 2
    }
    return songs.sortedWith(Comparator<Song> { a, b ->
        val byRank = rank(a).compareTo(rank(b))
        if (byRank != 0) return@Comparator byRank
        val codeA = Language.code(a.language); val codeB = Language.code(b.language)
        val byCount = (counts[codeB] ?: 0).compareTo(counts[codeA] ?: 0)
        if (byCount != 0) return@Comparator byCount
        val byCode = (codeA ?: "").compareTo(codeB ?: "")
        if (byCode != 0) return@Comparator byCode
        collator.compare(a.title, b.title)
    })
}
