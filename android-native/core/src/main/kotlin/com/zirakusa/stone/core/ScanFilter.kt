package com.zirakusa.stone.core

/**
 * Ajustes › Escanear › «Ocultar audios cortos o pequeños»: songs (never videos) shorter than [minDurationMs] or smaller
 * than [minBytes] stay out of the library, like ringtones, notification sounds and app clips. 0 turns a limit off.
 * An unknown duration or size (0) never hides a song. The file is not touched and «Mostrar» brings it back. Pure.
 */
data class ScanFilter(val minDurationMs: Long = 0, val minBytes: Long = 0) {
    val active: Boolean get() = minDurationMs > 0 || minBytes > 0

    fun tooSmall(song: Song): Boolean = !song.isVideo &&
        ((minDurationMs > 0 && song.durationMs in 1 until minDurationMs) || (minBytes > 0 && song.size in 1 until minBytes))

    companion object {
        val OFF = ScanFilter()
        /** Choices offered on screen; the MCP tool accepts any value up to the last one. */
        val durationChoicesSeconds = listOf(0, 15, 30, 60, 120)
        val sizeChoicesKb = listOf(0, 100, 300, 1000)
        const val MAX_SECONDS = 600
        const val MAX_KB = 10_000
    }
}
