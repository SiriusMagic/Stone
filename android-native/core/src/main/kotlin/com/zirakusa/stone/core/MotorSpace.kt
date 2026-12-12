package com.zirakusa.stone.core

import java.util.Locale

/**
 * Cuánto ocupará la biblioteca convertida al motor (`.mpt4`), para avisar antes de empezar.
 * Bytes por segundo medidos con música estéreo a 44,1 kHz (MP3 320 kbps de 3 min → Cine 20 MB, Equilibrada 12, Eco 6).
 */
object MotorSpace {
    private val bytesPerSecond = longArrayOf(112_000, 70_000, 34_000)

    /** Bytes aproximados para [totalDurationMs] en la calidad 0 Cine, 1 Equilibrada o 2 Eco (otra = Cine, como Rust). */
    fun estimate(totalDurationMs: Long, quality: Int): Long =
        totalDurationMs.coerceAtLeast(0) / 1000 * bytesPerSecond.getOrElse(quality) { bytesPerSecond[0] }

    /** «850 MB», «2,4 GB» (coma decimal, como en español). */
    fun label(bytes: Long): String = when {
        bytes >= 1_000_000_000 -> String.format(Locale.ROOT, "%.1f GB", bytes / 1e9).replace('.', ',')
        bytes >= 1_000_000 -> "${bytes / 1_000_000} MB"
        else -> "${(bytes / 1000).coerceAtLeast(if (bytes > 0) 1 else 0)} KB"
    }
}
