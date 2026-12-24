package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvertedTwinsTest {
    private fun file(name: String, folder: String = "Rock", ms: Long = 180_000, title: String = name.substringBeforeLast('.'),
        artist: String = "Ana", video: Boolean = false, dir: String = folder) = ConvertedTwins.File(
        Song("content://t/$dir/$name", title, artist, "", folder, ms, 10, 10, isVideo = video, fileName = name), name,
        own = name.endsWith(".mmpt2") || name.endsWith(".mmpt5"))
    private fun hidden(vararg files: ConvertedTwins.File) =
        ConvertedTwins.of(files.toList()).map { (o, m) -> o.substringAfterLast('/') to m.substringAfterLast('/') }.toSet()

    @Test fun `the original gives way to its conversion`() =
        assertEquals(setOf("a.mp3" to "a.mmpt2"), hidden(file("a.mp3"), file("a.mmpt2", ms = 180_050), file("b.mp3")))

    @Test fun `also in another folder when title and artist agree`() {
        assertEquals(setOf("Mi_tema.mp3" to "Mi_tema.mmpt2"),
            hidden(file("Mi_tema.mp3"), file("Mi_tema.mmpt2", folder = "Convertidas", title = "Mi tema")))
        assertTrue(hidden(file("a.mp3"), file("a.mmpt2", folder = "Convertidas", artist = "Luis")).isEmpty())
        assertTrue(hidden(file("a.mp3", title = "Otra"), file("a.mmpt2", folder = "Convertidas")).isEmpty())
    }

    @Test fun `a different or unknown length shows both`() {
        assertTrue(hidden(file("a.mp3"), file("a.mmpt2", ms = 182_000)).isEmpty())
        assertTrue(hidden(file("a.mp3", ms = 0), file("a.mmpt2")).isEmpty())
        assertTrue(hidden(file("a.mp3", ms = 0), file("a.mmpt2", ms = 0)).isEmpty())
    }

    @Test fun `a file without a known name is never hidden`() {
        val nameless = file("a.mp3").copy(name = "")
        assertTrue(ConvertedTwins.of(listOf(nameless, file("a.mmpt2"))).isEmpty())
    }

    @Test fun `audio is not the twin of a video`() =
        assertTrue(hidden(file("a.mp4", video = true), file("a.mmpt2")).isEmpty())

    @Test fun `two originals and one conversion are all shown`() {
        assertTrue(hidden(file("a.mp3"), file("a.m4a"), file("a.mmpt2")).isEmpty())
        assertEquals(setOf("a.mp3" to "a.mmpt2", "a.m4a" to "a.mmpt2"),
            hidden(file("a.mp3"), file("a.m4a"), file("a.mmpt2"), file("a (2).mmpt2")))
    }

    @Test fun `two originals never lose more songs than conversions exist`() {
        // «a (2).mp3» es otra canción con su propia conversión.
        val files = arrayOf(file("a.mp3"), file("a (2).mp3"), file("a.mmpt2"), file("a (2).mmpt2"))
        assertEquals(setOf("a.mp3" to "a.mmpt2", "a (2).mp3" to "a (2).mmpt2"), hidden(*files))
        assertTrue(hidden(file("a.mp3"), file("a (2).mp3"), file("a (2).mmpt2")).isEmpty())
    }

    @Test fun `videos too`() =
        assertEquals(setOf("clip.mp4" to "clip.mmpt5"), hidden(file("clip.mp4", video = true), file("clip.mmpt5", video = true)))
}
