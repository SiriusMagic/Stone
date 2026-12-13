package com.zirakusa.stone.nativeapp.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.isActive
import kotlin.math.floor

/** Reglas puras de la barra de segmentos (sin Compose), con pruebas. */
object SegmentBarRules {
    /** Segmentos fijos para un avance real [progress] (0..1): nunca más de lo hecho; al menos uno mientras carga. */
    fun fixedFor(progress: Float, total: Int): Int =
        floor(progress.coerceIn(0f, 1f) * total).toInt().coerceIn(1, total)

    /** Sin avance conocido, la barra se llena despacio pero se queda en el 90 %: nunca dice «listo» antes de tiempo. */
    fun waitingCap(total: Int): Int = (total * 9 / 10).coerceAtLeast(1)

    /** Cuántos segmentos se encienden por delante de los fijos en cada pulso, según la ronda (3, 4, 2, 3, 4…). */
    fun burstSpan(round: Int, fixed: Int, total: Int, pattern: List<Int> = PATTERN): Int =
        pattern[round % pattern.size].coerceAtMost(total - fixed).coerceAtLeast(0)

    /** Brillo del segmento [i] del pulso (0 = el primero tras los fijos): el más cercano, el más fuerte. */
    fun burstAlpha(i: Int, span: Int, level: Float): Float =
        if (span <= 0) 0f else (level * (1f - i.toFloat() / span * 0.55f)).coerceIn(0f, 1f)

    val PATTERN = listOf(3, 4, 2)
}

/**
 * Barra de carga de segmentos que se va acumulando: los segmentos hechos quedan fijos y, por delante, un grupo se
 * enciende y se apaga en pulsos («cargando»). Con [progress] (0..1) los fijos siguen el avance real (convertir,
 * descargar); sin él (null: abrir, escanear) se llena despacio, un segmento por pulso, hasta el 90 % y sigue latiendo.
 */
@Composable fun SegmentBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    segments: Int = 20,
    height: Dp = 6.dp,
    color: Color = StonePalette.Yellow,
    track: Color = StonePalette.Chip,
    upMillis: Int = 900,
    downMillis: Int = 750,
) {
    val level = remember { Animatable(0f) }
    var waitingFixed by remember { mutableIntStateOf(1) }
    var round by remember { mutableIntStateOf(0) }
    val latest by rememberUpdatedState(progress)
    LaunchedEffect(segments) {
        val pulses: suspend () -> Unit = {
            while (isActive) {
                level.animateTo(1f, tween(upMillis, easing = FastOutSlowInEasing))
                level.animateTo(0f, tween(downMillis, easing = FastOutSlowInEasing))
                round++
                if (latest == null && waitingFixed < SegmentBarRules.waitingCap(segments)) waitingFixed++
            }
        }
        // Como las animaciones infinitas de Compose: las pruebas la congelan en vez de esperarla para siempre.
        coroutineContext[InfiniteAnimationPolicy]?.onInfiniteOperation(pulses) ?: pulses()
    }
    val fixed = progress?.let { SegmentBarRules.fixedFor(it, segments) } ?: waitingFixed
    val span = SegmentBarRules.burstSpan(round, fixed, segments)
    Canvas(modifier.fillMaxWidth().height(height).semantics {
        progressBarRangeInfo = if (progress == null) ProgressBarRangeInfo.Indeterminate
            else ProgressBarRangeInfo(progress.coerceIn(0f, 1f), 0f..1f)
    }) {
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (segments - 1)) / segments
        val radius = CornerRadius(size.height / 2, size.height / 2)
        val glow = level.value
        for (i in 0 until segments) {
            val x = i * (w + gap)
            val tint = when {
                i < fixed -> color
                i - fixed < span -> track.blend(color, SegmentBarRules.burstAlpha(i - fixed, span, glow))
                else -> track
            }
            drawRoundRect(tint, Offset(x, 0f), Size(w, size.height), radius)
        }
    }
}

private fun Color.blend(other: Color, amount: Float) = Color(
    red + (other.red - red) * amount, green + (other.green - green) * amount,
    blue + (other.blue - blue) * amount, alpha + (other.alpha - alpha) * amount)
