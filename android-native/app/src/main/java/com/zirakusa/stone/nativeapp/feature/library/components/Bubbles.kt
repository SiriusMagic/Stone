package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.zirakusa.stone.nativeapp.feature.library.components.BubbleRules as R

/** Un borrado en marcha: las filas que se ven, y qué hacer cuando ya se deshicieron. */
internal class BubbleRequest(val ids: List<String>, val rows: List<Rect>, val delete: () -> Unit) {
    val elapsed = Animatable(0f)
}

/**
 * Animación de borrado: lo borrado se deshace en burbujas que suben y estallan. No bloquea la app: se puede
 * navegar mientras tanto, y puede haber varias a la vez.
 */
class BubbleState {
    private val spots = HashMap<String, Rect>()
    private val going = mutableStateMapOf<String, BubbleRequest>()
    internal val running = mutableStateListOf<BubbleRequest>()

    /** Cada fila avisa dónde está; `null` cuando sale de pantalla. */
    fun report(id: String, bounds: Rect?) {
        if (bounds == null || bounds.isEmpty) spots.remove(id) else spots[id] = bounds
    }

    /** Cuánto se ve la fila: 1 si no se está borrando. */
    fun alphaOf(id: String): Float = going[id]?.let { R.rowAlpha(it.elapsed.value) } ?: 1f

    /** Borra [chosen] con [delete] en cuanto sus filas se deshacen; si ninguna se ve en pantalla, de inmediato. */
    fun start(chosen: List<Song>, delete: () -> Unit) {
        val ids = chosen.map { it.id }
        val rows = ids.mapNotNull(spots::get)
        if (rows.isEmpty()) { delete(); return }
        val request = BubbleRequest(ids, rows, delete)
        ids.forEach { going[it] = request }
        running.add(request)
    }

    internal fun finish(request: BubbleRequest) {
        running.remove(request)
        // Si el borrado no se hizo, la fila vuelve a verse.
        request.ids.forEach { if (going[it] === request) going.remove(it) }
    }
}

/** Disponible para toda la app; sin proveedor (vistas de prueba) el borrado es inmediato. */
val LocalBubbles = compositionLocalOf<BubbleState?> { null }

/** La fila o tarjeta de [id] se deshace en burbujas al borrarla. */
@Composable internal fun Modifier.bubbles(id: String): Modifier {
    val state = LocalBubbles.current ?: return this
    DisposableEffect(state, id) { onDispose { state.report(id, null) } }
    return onGloballyPositioned { state.report(id, it.boundsInRoot()) }.graphicsLayer { alpha = state.alphaOf(id) }
}

/** Dibuja las burbujas en la raíz de la app. No consume toques: la lista de abajo sigue funcionando. */
@Composable fun BubbleHost(state: BubbleState) {
    state.running.forEach { request -> key(request) { BubbleOverlay(request) { state.finish(request) } } }
}

@Composable private fun BubbleOverlay(request: BubbleRequest, onEnd: () -> Unit) {
    val unit = with(LocalDensity.current) { 1.dp.toPx() }
    val bubbles = remember(request, unit) {
        val each = R.perRow(request.rows.size)
        request.rows.flatMapIndexed { i, row -> R.of(row, each, unit, seed = request.ids.hashCode() + i) }
    }
    val tones = listOf(Color.White, StonePalette.Yellow, SOAP)
    LaunchedEffect(request) {
        snapshotFlow { request.elapsed.value >= R.DISSOLVE_MS }.first { it }
        request.delete()
    }
    // Con las animaciones del teléfono apagadas termina en el acto.
    LaunchedEffect(request) {
        request.elapsed.animateTo(R.TOTAL_MS, tween(R.TOTAL_MS.toInt(), easing = LinearEasing))
        onEnd()
    }
    Canvas(Modifier.fillMaxSize()) {
        val ms = request.elapsed.value
        bubbles.forEach { b -> R.at(b, ms)?.let { bubble(it, tones[b.tone], unit) } }
    }
}

/** Piel fina, casi transparente, con un brillo arriba a la izquierda; al estallar, un aro y gotas. */
private fun DrawScope.bubble(f: BubbleFrame, tone: Color, unit: Float) {
    if (f.pop == 0f) {
        drawCircle(tone.copy(alpha = .16f), f.radius, f.center)
        drawCircle(tone.copy(alpha = .75f), f.radius, f.center, style = Stroke(1.2f * unit))
        drawCircle(Color.White.copy(alpha = .85f), f.radius * .18f, f.center - Offset(f.radius * .4f, f.radius * .42f))
        return
    }
    drawCircle(tone.copy(alpha = .5f * f.alpha), f.radius, f.center, style = Stroke(1f * unit * f.alpha))
    repeat(DROPS) { i ->
        val a = i * 2f * PI.toFloat() / DROPS
        val far = f.radius * (1f + .5f * f.pop)
        drawCircle(tone.copy(alpha = .8f * f.alpha), 1.1f * unit, f.center + Offset(cos(a) * far, sin(a) * far))
    }
}

private const val DROPS = 6
private val SOAP = Color(0xFF9FD8FF)
