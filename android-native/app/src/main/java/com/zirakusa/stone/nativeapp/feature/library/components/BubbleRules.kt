package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Una burbuja: nace en [from] a los [bornMs], sube [rise] y estalla [lifeMs] después. Todo en píxeles y milisegundos. */
data class Bubble(val from: Offset, val radius: Float, val rise: Float, val sway: Float, val phase: Float,
    val bornMs: Float, val lifeMs: Float, val tone: Int)

/** Una burbuja en un instante. [pop]: 0 mientras flota, de 0 a 1 al estallar. */
data class BubbleFrame(val center: Offset, val radius: Float, val alpha: Float, val pop: Float)

/**
 * Reglas puras de la animación de borrado: la fila se deshace en burbujas que suben, se mecen y estallan.
 * Sin dibujo, para poder probarlas en la JVM.
 */
object BubbleRules {
    /** Lo que tarda la fila en deshacerse. Entonces ya se borra, y las burbujas terminan solas. */
    const val DISSOLVE_MS = 380f
    /** Cuándo nace la última burbuja. */
    const val BIRTH_MS = 260f
    const val MIN_LIFE_MS = 420f
    const val MAX_LIFE_MS = 780f
    const val TOTAL_MS = BIRTH_MS + MAX_LIFE_MS
    /** Las burbujas de todas las filas juntas: muchas filas no hacen trabajar más al teléfono. */
    const val MOST = 160
    const val PER_ROW = 26
    const val TONES = 3
    private const val POP_FROM = .8f
    private const val GROWN_AT = .22f

    fun perRow(rows: Int): Int = if (rows <= 0) 0 else min(PER_ROW, (MOST / rows).coerceAtLeast(1))

    /** Las burbujas de una fila que ocupa [row]. [unit] es 1 dp en píxeles; el mismo [seed] da siempre las mismas. */
    fun of(row: Rect, count: Int, unit: Float, seed: Int): List<Bubble> {
        val random = Random(seed)
        return List(count) { i ->
            // Repartidas a lo ancho, con algo de azar: sin huecos ni montones.
            val across = (i + random.nextFloat()) / count
            val small = random.nextFloat()
            Bubble(from = Offset(row.left + across * row.width, row.top + (.2f + .6f * random.nextFloat()) * row.height),
                radius = (3f + 11f * small * small) * unit, rise = (45f + 85f * random.nextFloat()) * unit,
                sway = (3f + 7f * random.nextFloat()) * unit, phase = random.nextFloat() * 2f * PI.toFloat(),
                bornMs = random.nextFloat() * BIRTH_MS, lifeMs = MIN_LIFE_MS + random.nextFloat() * (MAX_LIFE_MS - MIN_LIFE_MS),
                tone = random.nextInt(TONES))
        }
    }

    /** Cómo se ve [bubble] a los [ms], o `null` si aún no nace o ya estalló. */
    fun at(bubble: Bubble, ms: Float): BubbleFrame? {
        val t = (ms - bubble.bornMs) / bubble.lifeMs
        if (t < 0f || t >= 1f) return null
        val grown = (t / GROWN_AT).coerceAtMost(1f).let { 1f - (1f - it) * (1f - it) }
        val pop = ((t - POP_FROM) / (1f - POP_FROM)).coerceAtLeast(0f)
        val up = 1f - (1f - t) * (1f - t)
        val center = Offset(bubble.from.x + bubble.sway * sin(bubble.phase + t * 2f * PI.toFloat()) * t, bubble.from.y - bubble.rise * up)
        return BubbleFrame(center, bubble.radius * grown * (1f + .45f * pop), 1f - pop, pop)
    }

    /** Cuánto se ve todavía la fila a los [ms]. */
    fun rowAlpha(ms: Float): Float = (1f - ms / DISSOLVE_MS).coerceIn(0f, 1f)
}
