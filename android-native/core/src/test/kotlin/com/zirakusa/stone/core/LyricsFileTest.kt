package com.zirakusa.stone.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsFileTest {
    @Test fun readsLrcInTheUsualEncodings() {
        val lrc = "[00:12.00] Hola\r\n[00:15.50] Adiós\r\n"
        assertEquals("[00:12.00] Hola\n[00:15.50] Adiós", LyricsFile.decode(lrc.toByteArray()))
        assertEquals("[00:12.00] Hola\n[00:15.50] Adiós",
            LyricsFile.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + lrc.toByteArray()))
        assertEquals("[00:12.00] Hola\n[00:15.50] Adiós",
            LyricsFile.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + lrc.toByteArray(Charsets.UTF_16LE)))
        assertEquals("Canción", LyricsFile.decode("Canción".toByteArray(Charsets.ISO_8859_1)))
        // What the editor gets parses as synced lyrics.
        assertEquals(2, LyricsParser.parse(LyricsFile.decode(lrc.toByteArray())!!).synced.size)
    }

    @Test fun refusesWhatIsNotLyrics() {
        assertNull(LyricsFile.decode(ByteArray(0)))
        assertNull(LyricsFile.decode("  \n ".toByteArray()))
        assertNull(LyricsFile.decode(byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x7F)))
        assertNull(LyricsFile.decode(ByteArray(LyricsFile.MAX_BYTES + 1) { 'a'.code.toByte() }))
    }
}
