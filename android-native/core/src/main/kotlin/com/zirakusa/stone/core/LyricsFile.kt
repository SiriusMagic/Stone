package com.zirakusa.stone.core

/**
 * A loose lyrics file (`.lrc` or `.txt`) the person picks with Android's file picker, read as text for the lyrics
 * editor. UTF-8 (with or without BOM) and UTF-16 with BOM are understood; anything else that is not valid UTF-8 is
 * read as Latin-1, as old `.lrc` files often are. Binary files, empty files and files over [MAX_BYTES] are refused.
 */
object LyricsFile {
    const val MAX_BYTES = 512 * 1024

    /** The text of [bytes], with Windows line ends made plain, or null when it is not a lyrics file. */
    fun decode(bytes: ByteArray): String? {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return null
        val text = when {
            bytes.startsWith(0xEF, 0xBB, 0xBF) -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            bytes.startsWith(0xFF, 0xFE) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            bytes.startsWith(0xFE, 0xFF) -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            else -> utf8(bytes) ?: String(bytes, Charsets.ISO_8859_1)
        }
        if (text.any { it == '\u0000' || (it < ' ' && it != '\n' && it != '\r' && it != '\t') }) return null
        return text.replace("\r\n", "\n").replace('\r', '\n').trim().ifEmpty { null }
    }

    private fun ByteArray.startsWith(vararg prefix: Int) =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it].toByte() }

    private fun utf8(bytes: ByteArray): String? = runCatching {
        Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    }.getOrNull()
}
