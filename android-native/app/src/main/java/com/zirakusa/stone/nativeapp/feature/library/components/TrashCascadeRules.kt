package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.ui.geometry.Offset
import kotlin.math.max
import kotlin.math.pow

/**
 * Reglas puras de la animación de borrado: cuándo sale cada letra, cuándo sale la portada, cómo acelera
 * y por dónde vuela hasta la papelera. Sin dibujo, para poder probarlas en la JVM.
 */
object TrashCascadeRules {
    /** Tiempo entre la salida de una letra y la siguiente. */
    const val STEP_MS = 60f
    /** Lo que tarda una pieza (letra o portada) en llegar a la papelera. */
    const val FLIGHT_MS = 720f
    /** Pausa entre la última letra y la portada. */
    const val COVER_GAP_MS = 120f

    /** Momento en que sale la letra número [order] (0 = la primera). */
    fun letterDelay(order: Int): Float = order * STEP_MS

    /** Momento en que sale la portada, después de [letters] letras. */
    fun coverDelay(letters: Int): Float = letters * STEP_MS + COVER_GAP_MS

    /** Duración total: hasta que llega la última pieza. */
    fun totalMs(letters: Int): Float = coverDelay(letters) + FLIGHT_MS

    /** Progreso de una pieza que sale en [delayMs]. Negativo = todavía no sale. */
    fun flightT(elapsedMs: Float, delayMs: Float): Float = (elapsedMs - delayMs) / FLIGHT_MS

    /** Aceleración suave: entra y sale despacio. Acepta valores fuera de 0..1 y los acota. */
    fun ease(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return if (c < .5f) 2f * c * c else 1f - (-2f * c + 2f).pow(2) / 2f
    }

    /** Punto de una curva cuadrática entre [p0] y [p2] con control [p1], en [t] 0..1. */
    fun quadBezier(p0: Offset, p1: Offset, p2: Offset, t: Float): Offset {
        val mt = 1f - t
        return Offset(
            mt * mt * p0.x + 2f * mt * t * p1.x + t * t * p2.x,
            mt * mt * p0.y + 2f * mt * t * p1.y + t * t * p2.y,
        )
    }

    /** Punto de control: la pieza baja un poco y luego sube a la papelera. [unit] es 1 dp en píxeles. */
    fun control(start: Offset, target: Offset, unit: Float): Offset =
        Offset(start.x + (target.x - start.x) * .25f, max(start.y, target.y) + 80f * unit)
}
