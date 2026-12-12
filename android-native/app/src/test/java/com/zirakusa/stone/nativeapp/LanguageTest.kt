package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.tags.LanguageTagReader
import com.zirakusa.stone.nativeapp.feature.library.languageOrder
import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** The language tag is read from the start of a file, and the songs are ordered by it. */
class LanguageTest {
    private fun syncSafe(n: Int) = byteArrayOf(((n shr 21) and 0x7f).toByte(), ((n shr 14) and 0x7f).toByte(),
        ((n shr 7) and 0x7f).toByte(), (n and 0x7f).toByte())

    /** An ID3v2.4 tag with one TLAN frame (UTF-8) holding [language]. */
    private fun id3(language: String): ByteArray {
        val payload = byteArrayOf(3) + language.toByteArray(Charsets.UTF_8)
        val frame = "TLAN".toByteArray() + syncSafe(payload.size) + byteArrayOf(0, 0) + payload
        return "ID3".toByteArray() + byteArrayOf(4, 0, 0) + syncSafe(frame.size) + frame
    }

    /** A FLAC stream (no audio) with one Vorbis comment block holding «LANGUAGE=…». */
    private fun flac(language: String): ByteArray {
        val entry = "LANGUAGE=$language".toByteArray()
        fun le32(n: Int) = byteArrayOf(n.toByte(), (n shr 8).toByte(), (n shr 16).toByte(), (n shr 24).toByte())
        val comments = le32(0) + le32(1) + le32(entry.size) + entry
        val header = byteArrayOf(0x84.toByte(), 0, 0, comments.size.toByte())   // last block, type 4, 24-bit length
        return "fLaC".toByteArray() + header + comments
    }

    @Test fun readsTheLanguageOfAnMp3AndOfAFlac() {
        assertEquals("eng", LanguageTagReader.read(id3("eng")))
        assertEquals("Español", LanguageTagReader.read(id3("Español")))
        assertEquals("spa", LanguageTagReader.read(flac("spa")))
    }

    @Test fun aFileWithoutLanguageGivesNothing() {
        assertEquals("", LanguageTagReader.read(ByteArray(0)))
        assertEquals("", LanguageTagReader.read("ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, 0)))
        assertEquals("", LanguageTagReader.read("fLaC".toByteArray()))
    }

    private fun song(title: String, language: String) = Song("local:$title", title, "", "", "", 0, 0, 0, language = language, languageChecked = true)

    @Test fun ascendingPutsNoTagFirstThenTheMostSongsThenUnknown() {
        val songs = listOf(song("E", "xx"), song("D", "spa"), song("C", "English"), song("B", ""), song("A", "eng"))
        val ascending = languageOrder(songs, Collator.getInstance(Locale("es"))).map { it.title }
        assertEquals(listOf("B", "A", "C", "D", "E"), ascending)     // none · English ×2 · Spanish · unknown
        assertEquals(ascending.reversed(), languageOrder(songs, Collator.getInstance(Locale("es"))).map { it.title }.reversed())
    }
}
