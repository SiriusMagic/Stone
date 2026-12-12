package com.zirakusa.stone.nativeapp.data.library.tags

import java.nio.charset.Charset

/**
 * The language tag of a song, read from the start of its file: ID3v2 «TLAN» (MP3) or the Vorbis comment «LANGUAGE»
 * (FLAC). Returns the tag as written, or "" when there is none. Pure bytes in, so it is tested without Android.
 * M4A and OGG are not read yet: their language is not in these places.
 */
object LanguageTagReader {
    /** How much of the file's start is read: the tags of a normal song fit in it. */
    const val HEAD = 256 * 1024

    fun read(head: ByteArray): String {
        val id3Size = id3Size(head)
        val fromId3 = if (id3Size > 0) id3Language(head, id3Size) else ""
        if (fromId3.isNotEmpty()) return fromId3
        return flacLanguage(head, if (id3Size > 0) id3Size else 0)
    }

    /** Whole size of the ID3v2 tag at the start (header included), or 0 when there is none or it is cut off. */
    private fun id3Size(head: ByteArray): Int {
        if (head.size < 10 || text(head, 0, 3) != "ID3") return 0
        val total = 10 + syncSafe(head, 6)
        return if (total <= head.size) total else 0
    }

    private fun id3Language(head: ByteArray, tagEnd: Int): String {
        val version = head[3].toInt()
        var pos = 10
        while (pos + 10 <= tagEnd) {
            val id = text(head, pos, 4)
            if (id.isEmpty() || id[0] == '\u0000') break
            val size = if (version == 4) syncSafe(head, pos + 4) else bigEndian32(head, pos + 4)
            if (size <= 0 || pos + 10 + size > tagEnd) break
            if (id == "TLAN") return frameText(head, pos + 10, size)
            pos += 10 + size
        }
        return ""
    }

    /** An ID3 text frame: one encoding byte, then the text (ISO-8859-1, UTF-16 with BOM, UTF-16BE or UTF-8). */
    private fun frameText(head: ByteArray, from: Int, size: Int): String {
        val charset = when (head[from].toInt()) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return String(head, from + 1, size - 1, charset).trim { it <= ' ' || it == '\u0000' }
    }

    private fun flacLanguage(head: ByteArray, start: Int): String {
        if (head.size < start + 4 || text(head, start, 4) != "fLaC") return ""
        var offset = start + 4
        while (offset + 4 <= head.size) {
            val last = head[offset].toInt() and 0x80 != 0
            val type = head[offset].toInt() and 0x7f
            val length = ((head[offset + 1].toInt() and 0xff) shl 16) or ((head[offset + 2].toInt() and 0xff) shl 8) or (head[offset + 3].toInt() and 0xff)
            val data = offset + 4
            if (data + length > head.size) return ""
            if (type == VORBIS_COMMENT) return vorbisLanguage(head, data, data + length)
            if (last) return ""
            offset = data + length
        }
        return ""
    }

    /** Vorbis comments are little-endian: the vendor string, then «KEY=value» entries. */
    private fun vorbisLanguage(head: ByteArray, from: Int, end: Int): String {
        var pos = from
        if (pos + 4 > end) return ""
        pos += 4 + littleEndian32(head, pos)
        if (pos + 4 > end) return ""
        val count = littleEndian32(head, pos)
        pos += 4
        repeat(count) {
            if (pos + 4 > end) return ""
            val length = littleEndian32(head, pos)
            pos += 4
            if (length < 0 || pos + length > end) return ""
            val entry = text(head, pos, length, Charsets.UTF_8)
            pos += length
            if (entry.substringBefore('=').equals("LANGUAGE", ignoreCase = true)) return entry.substringAfter('=').trim()
        }
        return ""
    }

    private const val VORBIS_COMMENT = 4

    private fun text(bytes: ByteArray, from: Int, length: Int, charset: Charset = Charsets.ISO_8859_1): String =
        if (from < 0 || from + length > bytes.size) "" else String(bytes, from, length, charset)

    private fun syncSafe(bytes: ByteArray, at: Int) = ((bytes[at].toInt() and 0x7f) shl 21) or ((bytes[at + 1].toInt() and 0x7f) shl 14) or
        ((bytes[at + 2].toInt() and 0x7f) shl 7) or (bytes[at + 3].toInt() and 0x7f)

    private fun bigEndian32(bytes: ByteArray, at: Int) = ((bytes[at].toInt() and 0xff) shl 24) or ((bytes[at + 1].toInt() and 0xff) shl 16) or
        ((bytes[at + 2].toInt() and 0xff) shl 8) or (bytes[at + 3].toInt() and 0xff)

    private fun littleEndian32(bytes: ByteArray, at: Int) = (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8) or
        ((bytes[at + 2].toInt() and 0xff) shl 16) or ((bytes[at + 3].toInt() and 0xff) shl 24)
}
