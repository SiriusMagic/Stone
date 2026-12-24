package com.zirakusa.stone.nativeapp.data.persistence

import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Writes a finished copy into a document the person chose, which may already hold something (an older copy): its bytes
 * are kept in the cache first (up to [MAX_BYTES]), and if writing the new copy fails they are written back. The result
 * says what happened to what the document held, and never claims nothing was lost when that could not be checked.
 * Pure apart from the cache file, for the tests.
 */
internal object SafeDocumentWrite {
    /** Room kept for what the document held: the size of the biggest copy Stone accepts. */
    const val MAX_BYTES = StoneBackup.MAX_CHARS.toLong()

    enum class Outcome {
        WRITTEN,
        /** Failed; the document was empty (or new), so nothing was lost. */
        FAILED_WAS_EMPTY,
        /** Failed; the document got its earlier content back. */
        FAILED_OLD_KEPT,
        /** Failed and the earlier content could not be written back. */
        FAILED_OLD_LOST,
        /** Failed, and what the document held could not be read beforehand: it may have had content, now unknown. */
        FAILED_OLD_UNKNOWN,
        /** The document holds more than [MAX_BYTES]: it was not touched. */
        TOO_LARGE,
    }

    /**
     * [read] opens what the document holds now (it may throw or give null when it cannot be read); [write] opens it
     * truncated for writing. [cache] is where the earlier content waits while the new one is written.
     */
    fun write(bytes: ByteArray, cache: File, read: () -> InputStream?, write: () -> OutputStream): Outcome {
        val kept = File(cache, "backup-previous-${System.nanoTime()}")
        try {
            // null: unknown (could not be read); -1: too large; otherwise the bytes it held.
            val had: Long? = runCatching { read()?.use { input -> copyCapped(input, kept) } }.getOrNull()
            if (had != null && had < 0) return Outcome.TOO_LARGE
            val ok = runCatching { write().use { it.write(bytes); it.flush() } }.isSuccess
            if (ok) return Outcome.WRITTEN
            if (had == null) return Outcome.FAILED_OLD_UNKNOWN
            if (had == 0L) return Outcome.FAILED_WAS_EMPTY
            val back = runCatching { write().use { out -> kept.inputStream().use { it.copyTo(out) }; out.flush() } }.isSuccess
            return if (back) Outcome.FAILED_OLD_KEPT else Outcome.FAILED_OLD_LOST
        } finally { kept.delete() }
    }

    /** Copies [input] into [file]; the number of bytes, or -1 (and nothing kept) when it passes [MAX_BYTES]. */
    private fun copyCapped(input: InputStream, file: File): Long {
        var total = 0L
        file.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer); if (n < 0) break
                total += n
                if (total > MAX_BYTES) { out.close(); file.delete(); return -1 }
                out.write(buffer, 0, n)
            }
        }
        return total
    }
}
