package com.zirakusa.stone.nativeapp.feature.library.components

import kotlin.random.Random

/** Una burbuja que viaja en curva desde el botón «Borrar» hasta la papelera. Datos puros, sin Android. */
data class TrashBubble(
    val startX: Float, val startY: Float,
    val controlX: Float, val controlY: Float,
    val endX: Float, val endY: Float,
    /** Fracción del vuelo (0..1) en que la burbuja sale; todas llegan a la papelera en el mismo instante. */
    val delay: Float,
    val radius: Float,
)

/** Posición, tamaño y opacidad de una burbuja en un instante. */
data class TrashBubbleFrame(val x: Float, val y: Float, val radius: Float, val alpha: Float)

/** Reglas puras del vuelo de las burbujas al basurero. Las coordenadas van en píxeles. */
object TrashFlight {
    const val COUNT = 14
    const val DURATION_MS = 950

    /** Reparte [COUNT] burbujas desde [fromX],[fromY] hasta la papelera en [toX],[toY]. [unit] = 1 dp en píxeles. */
    fun plan(fromX: Float, fromY: Float, toX: Float, toY: Float, unit: Float, random: Random = Random.Default): List<TrashBubble> =
        List(COUNT) {
            val startX = fromX + (random.nextFloat() - 0.5f) * 56f * unit
            val startY = fromY + (random.nextFloat() - 0.5f) * 20f * unit
            val endX = toX + (random.nextFloat() - 0.5f) * 8f * unit
            val endY = toY + (random.nextFloat() - 0.5f) * 8f * unit
            // El control de la curva se eleva: la burbuja sube y luego cae hacia el basurero.
            val controlX = (startX + endX) / 2f + (random.nextFloat() - 0.5f) * 90f * unit
            val controlY = (startY + endY) / 2f - (60f + random.nextFloat() * 90f) * unit
            TrashBubble(startX, startY, controlX, controlY, endX, endY,
                delay = random.nextFloat() * 0.3f, radius = (5f + random.nextFloat() * 5f) * unit)
        }

    /** Dónde está una burbuja cuando el vuelo va en [progress] (0..1), o null si aún no sale o ya llegó. */
    fun frame(bubble: TrashBubble, progress: Float): TrashBubbleFrame? {
        if (progress < bubble.delay) return null
        val t = ((progress - bubble.delay) / (1f - bubble.delay)).coerceIn(0f, 1f)
        if (t >= 1f) return null
        val e = t * t // acelera hacia la papelera
        val u = 1f - e
        val x = u * u * bubble.startX + 2f * u * e * bubble.controlX + e * e * bubble.endX
        val y = u * u * bubble.startY + 2f * u * e * bubble.controlY + e * e * bubble.endY
        val radius = bubble.radius * (1f - 0.6f * e)
        val appear = (t * 8f).coerceAtMost(1f)
        val vanish = if (t > 0.8f) (1f - t) / 0.2f else 1f
        return TrashBubbleFrame(x, y, radius, appear * vanish)
    }
}
