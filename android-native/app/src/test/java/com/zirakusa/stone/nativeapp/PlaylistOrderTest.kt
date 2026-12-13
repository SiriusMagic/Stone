package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.components.PlaylistOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** The sort button inside a playlist: the order added is the default, the others reorder a copy. */
class PlaylistOrderTest {
    private fun song(title: String, artist: String, ms: Long) = Song("u:$title", title, artist, "", "", ms, 0, 0)
    private val songs = listOf(song("b", "Z", 300), song("c", "A", 100), song("a", "M", 200))

    @Test fun addedKeepsTheListAsIs() = assertEquals(songs, PlaylistOrder.Added.apply(songs))

    @Test fun titleArtistAndDurationReorder() {
        assertEquals(listOf("a", "b", "c"), PlaylistOrder.Title.apply(songs).map { it.title })
        assertEquals(listOf("c", "a", "b"), PlaylistOrder.Artist.apply(songs).map { it.title })
        assertEquals(listOf("c", "a", "b"), PlaylistOrder.Duration.apply(songs).map { it.title })
    }
}
