package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VoicePlayTest {
    private fun song(n: Int, artist: String = "Otro", title: String = "Canción $n", genre: String = "", video: Boolean = false) =
        Song("content://m/$n", title, artist, "Álbum $n", "Music", 200_000, 1, 1, isVideo = video, genre = genre)
    private val songs = (1..60).map { song(it) } + listOf(song(100, "Soda Stéreo", "De música ligera"), song(101, "Gustavo Cerati", "Crimen"),
        song(102, "Otro", "Soda en la playa"), song(103, "Soda Stereo", "Clip", video = true), song(104, "Café Tacvba", genre = "Rock"))

    @Test fun everythingShuffledWithoutVideos() {
        val all = VoicePlay.search(songs, "  ", seed = 1)
        assertEquals(songs.count { !it.isVideo }, all.size); assertTrue(all.none { it.isVideo })
        assertNotEquals(songs.filter { !it.isVideo }, all)                                  // mixed
    }

    @Test fun searchArtistFirstAccentsIgnored() {
        val soda = VoicePlay.search(songs, "soda stereo")
        assertEquals(listOf("De música ligera"), soda.map { it.title })                     // «Stéreo» matches «stereo»; no videos
        assertEquals(listOf("De música ligera", "Soda en la playa"), VoicePlay.search(songs, "soda").map { it.title })
        assertEquals(listOf("Canción 104"), VoicePlay.search(songs, "rock").map { it.title })
        assertTrue(VoicePlay.search(songs, "metallica").isEmpty())
    }

    @Test fun dailyMixIsStableForTheDayAndPrefersFavourites() {
        val day = LocalDate.of(2026, 11, 23)
        val favs = setOf(song(5).id, song(7).id)
        val plays = mapOf(song(9).id to 40)
        val mix = VoicePlay.daily(songs, plays, favs, day)
        assertEquals(VoicePlay.DAILY, mix.size); assertTrue(mix.none { it.isVideo })
        assertEquals(mix, VoicePlay.daily(songs, plays, favs, day))                          // same all day
        assertNotEquals(mix, VoicePlay.daily(songs, plays, favs, day.plusDays(1)))          // another tomorrow
        assertTrue(favs.all { f -> mix.any { it.id == f } }); assertTrue(mix.any { it.id == song(9).id })
        assertFalse(mix.map { it.id }.toSet().size < mix.size)                             // no repeats
        assertTrue(VoicePlay.daily(emptyList(), emptyMap(), emptySet(), day).isEmpty())
    }

    @Test fun byTitlePicksTheNamedSong() {
        val lib = listOf(song(1, "Toxicity", "New Americana"), song(2, "Halsey", "New Americana (Remix)"),
            song(3, "Halsey", "Ghost"), song(4, "Halsey", "Ghost", video = true), song(5, "Uno", "Hola"), song(6, "Dos", "Hola"),
            song(7, "Soda Stereo", "Música ligera"))
        fun found(p: VoicePlay.Pick) = (p as VoicePlay.Pick.Found).song.id
        assertEquals(lib[0].id, found(VoicePlay.byTitle(lib, "new americana")))           // exact beats «starts with»
        assertEquals(lib[0].id, found(VoicePlay.byTitle(lib, "  NEW AMÉRICANA! ")))       // case, accents, punctuation
        assertEquals(lib[2].id, found(VoicePlay.byTitle(lib, "ghost")))                   // the song, not its video
        assertEquals(lib[6].id, found(VoicePlay.byTitle(lib, "musica ligera")))
        assertEquals(lib[1].id, found(VoicePlay.byTitle(lib, "remix")))                   // contained
        assertEquals(lib[6].id, found(VoicePlay.byTitle(lib, "soda stereo")))             // no title: the artist
        val both = VoicePlay.byTitle(lib, "hola") as VoicePlay.Pick.Ambiguous             // same title, two artists
        assertEquals(listOf("Uno", "Dos"), both.matches.map { it.artist })
        assertEquals(lib[5].id, found(VoicePlay.byTitle(lib, "hola", id = lib[5].id)))    // the person chose
        assertEquals(VoicePlay.Pick.NotFound, VoicePlay.byTitle(lib, "metallica"))
        assertEquals(VoicePlay.Pick.NotFound, VoicePlay.byTitle(lib, " ! "))
        assertEquals(VoicePlay.Pick.NotFound, VoicePlay.byTitle(lib, "hola", id = "nope"))
    }
}
