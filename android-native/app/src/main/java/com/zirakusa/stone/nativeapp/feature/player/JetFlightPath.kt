package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.ui.geometry.Offset
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Route of the jet that leaves the previous or next button when it is tapped: up over Play in a
 * dome, down the far side and back under Play to the same button. Points are spaced along the
 * curve so [at] moves the jet at an even speed.
 */
internal class JetFlightPath private constructor(private val points: List<Offset>, private val dist: FloatArray) {
    val start: Offset get() = points.first()
    val end: Offset get() = points.last()

    /** Where the jet is at [fraction] of the way (0–1) and which way it points, in radians. */
    fun at(fraction: Float): Pair<Offset, Float> {
        val target = fraction.coerceIn(0f, 1f) * dist.last()
        var i = 1
        while (i < points.lastIndex && dist[i] < target) i++
        val a = points[i - 1]; val b = points[i]
        val t = (target - dist[i - 1]) / (dist[i] - dist[i - 1]).coerceAtLeast(.0001f)
        val back = points[(i - 4).coerceAtLeast(0)]; val ahead = points[(i + 4).coerceAtMost(points.lastIndex)]
        return Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t) to atan2(ahead.y - back.y, ahead.x - back.x)
    }

    companion object {
        /**
         * [button] is the centre of the tapped button, [play] the centre of Play and [dome] how
         * high the jet climbs above them. [direction] is +1 for next (right side), -1 for previous.
         */
        fun build(button: Offset, play: Offset, dome: Float, direction: Int): JetFlightPath {
            val half = kotlin.math.abs(button.x - play.x) / .62f
            val s = if (direction > 0) 1f else -1f
            val base = button.y; val cx = play.x
            val near = Offset(cx + s * half * .62f, base)
            val far = Offset(cx - s * half * .62f, base)
            val top = Offset(cx, base - dome)
            val raw = ArrayList<Offset>()
            fun cubic(p0: Offset, p1: Offset, p2: Offset, p3: Offset, steps: Int) {
                for (k in (if (raw.isEmpty()) 0 else 1)..steps) {
                    val t = k.toFloat() / steps; val m = 1f - t
                    raw += p0 * (m * m * m) + p1 * (3 * m * m * t) + p2 * (3 * m * t * t) + p3 * (t * t * t)
                }
            }
            cubic(near, Offset(cx + s * half * 1.25f, base), Offset(cx + s * half * .95f, base - dome), top, 44)
            cubic(top, Offset(cx - s * half * .95f, base - dome), Offset(cx - s * half * 1.25f, base), far, 44)
            cubic(far, Offset(cx - s * half * .2f, base), Offset(cx + s * half * .2f, base), near, 32)
            val dist = FloatArray(raw.size)
            for (k in 1 until raw.size) dist[k] = dist[k - 1] + hypot(raw[k].x - raw[k - 1].x, raw[k].y - raw[k - 1].y)
            return JetFlightPath(raw, dist)
        }
    }
}
