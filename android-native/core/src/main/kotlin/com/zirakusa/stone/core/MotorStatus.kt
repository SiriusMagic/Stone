package com.zirakusa.stone.core

/**
 * Qué decirle a la persona sobre la conversión al motor, para que siempre sepa si de verdad avanza, si está en
 * pausa o si algo falló. Puro: la barra de estado, Ajustes y el MCP lo usan igual.
 */
object MotorStatus {
    enum class Kind { HIDDEN, INDEXING, WORKING, STALLED, PAUSED, FAILED, PROBLEMS }

    /** Sin avance durante este tiempo, una conversión en marcha se muestra como «sin avance». */
    const val STALL_MS = 90_000L

    /**
     * @param phase nombre de la fase (`IDLE`, `INDEXING`, `CONVERTING`, `COMPRESSING`, `PAUSED`, `FINISHED`, `FAILED`).
     * @param sinceUpdateMs tiempo desde el último avance publicado.
     */
    fun of(phase: String, failed: Int, sinceUpdateMs: Long): Kind = when (phase) {
        "INDEXING" -> if (sinceUpdateMs >= STALL_MS) Kind.STALLED else Kind.INDEXING
        "CONVERTING", "COMPRESSING" -> if (sinceUpdateMs >= STALL_MS) Kind.STALLED else Kind.WORKING
        "PAUSED" -> Kind.PAUSED
        "FAILED" -> Kind.FAILED
        "FINISHED" -> if (failed > 0) Kind.PROBLEMS else Kind.HIDDEN
        else -> Kind.HIDDEN
    }

    /** Porcentaje entero 0..100 a partir del avance 0..1. */
    fun percent(progress: Float): Int = (progress.coerceIn(0f, 1f) * 100).toInt()

    /** Guarda los últimos [max] problemas (título y motivo), el más reciente al final. */
    fun <T> keepLast(list: List<T>, item: T, max: Int = 50): List<T> = (list + item).takeLast(max)
}
