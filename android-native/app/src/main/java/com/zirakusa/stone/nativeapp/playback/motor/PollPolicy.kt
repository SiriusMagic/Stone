package com.zirakusa.stone.nativeapp.playback.motor

import com.zirakusa.stone.nativeapp.playback.control.AudioMode

/**
 * Cada cuántos milisegundos la app pregunta al motor su estado.
 *
 * Cada pregunta despierta la CPU. Más lento = menos despertares = menos batería. El motor
 * no cambia: solo cambia cuánto le preguntamos. Función pura, sin Android, con pruebas.
 */
object PollPolicy {
    /** Cine: barra de progreso y letra fluidas. */
    const val CINE_MS = 150L
    /** Balanceado y personalizado: suficiente para la interfaz, sin exigir la CPU. */
    const val BALANCED_MS = 500L
    /** Ahorro de batería: la interfaz se actualiza cada dos segundos. */
    const val ECO_MS = 2_000L
    /** Dormilón: el volumen ya está limitado; casi no hace falta preguntar. */
    const val SLEEPY_MS = 3_000L
    /** En pausa solo hace falta enterarse de cambios externos. */
    const val PAUSED_MS = 3_000L

    fun intervalMs(mode: AudioMode, playing: Boolean): Long {
        if (!playing) return PAUSED_MS
        return when (mode) {
            AudioMode.HIFI -> CINE_MS
            AudioMode.BALANCED, AudioMode.SPORTS, AudioMode.CUSTOM -> BALANCED_MS
            AudioMode.BATTERY -> ECO_MS
            AudioMode.SLEEPY -> SLEEPY_MS
        }
    }
}
