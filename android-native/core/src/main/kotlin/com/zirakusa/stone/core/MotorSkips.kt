package com.zirakusa.stone.core

/**
 * Seguro contra cierres en bucle: antes de convertir una canción, Stone apunta cuál es. Si al volver a empezar esa
 * marca sigue ahí, la app se cerró en mitad de esa canción, así que pasa a la lista de saltadas y no se reintenta
 * (sigue sonando desde el original). Las listas se guardan como texto, una fuente por línea.
 */
object MotorSkips {
    /** Lista de saltadas tras recuperar la marca de una conversión que no terminó. */
    fun recover(inProgress: String, skipped: String): String =
        if (inProgress.isBlank()) skipped else encode(decode(skipped) + inProgress)

    fun decode(text: String): Set<String> = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun encode(sources: Set<String>): String = sources.sorted().joinToString("\n")
}
