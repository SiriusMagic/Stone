package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.feature.library.components.TrashCascadeRules as R

/** Dónde está la papelera en pantalla. La barra de acciones la mide; la animación la lee al empezar. */
class BinAnchor {
    var center: Offset? = null
}

/** Una animación pendiente: qué canción vuela, hacia dónde, y qué hacer al terminar (borrar). */
class CascadeRequest(val title: String, val artist: String, val bin: BinAnchor, val onDone: () -> Unit)

/**
 * Cola de animaciones de borrado. Se dibujan sobre la app sin bloquearla: se puede seguir navegando y cada
 * borrado se completa al terminar su animación.
 */
class TrashCascadeState {
    internal val queue = mutableStateListOf<CascadeRequest>()

    /** Si la papelera aún no está medida, no hay animación: se completa de inmediato. */
    fun start(title: String, artist: String, bin: BinAnchor, onDone: () -> Unit) {
        if (bin.center == null) onDone() else queue.add(CascadeRequest(title, artist, bin, onDone))
    }
}

/** Disponible para toda la app; sin proveedor (vistas de prueba) el borrado es inmediato. */
val LocalTrashCascade = compositionLocalOf<TrashCascadeState?> { null }

/** Dibuja la animación en la raíz de la app. No consume toques: la lista de abajo sigue funcionando. */
@Composable fun TrashCascadeHost(state: TrashCascadeState) {
    val current = state.queue.firstOrNull() ?: return
    key(current) {
        CascadeOverlay(current, onDone = { state.queue.remove(current); current.onDone() })
    }
}

/** La animación: letras que salen una a una, vuelan a la papelera y al final cae la portada. */
@Composable private fun CascadeOverlay(req: CascadeRequest, onDone: () -> Unit) {
    val title = req.title
    val artist = req.artist
    val glyphs = remember(title, artist) { buildGlyphs(title, artist) }
    val slots = title.length + artist.length
    val hideAt = remember(glyphs) { FloatArray(slots) { -1f }.also { a -> glyphs.forEach { a[it.slot] = R.letterDelay(it.order) } } }
    val spots = remember(title, artist) { CascadeSpots(slots) }
    val coverDelay = R.coverDelay(glyphs.size)
    val totalMs = R.totalMs(glyphs.size)
    val elapsed = remember { Animatable(0f) }
    val finished by rememberUpdatedState(onDone)
    val measurer = rememberTextMeasurer()
    val unit = with(LocalDensity.current) { 1.dp.toPx() }
    val coverPx = with(LocalDensity.current) { 48.dp.toPx() }

    LaunchedEffect(req) {
        elapsed.animateTo(totalMs, tween(totalMs.toInt(), easing = LinearEasing))
        finished()
    }

    // Sin fondo ni clics: los toques atraviesan la capa y llegan a la lista.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.padding(top = 72.dp, start = 16.dp, end = 16.dp).widthIn(max = 420.dp).fillMaxWidth()
                .background(Color(0xFF1A1508).copy(alpha = .94f), RoundedCornerShape(16.dp))
                .border(1.dp, Color(0xFF2C2410), RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF2A2310))
                    .onGloballyPositioned { spots.cover = it.boundsInRoot().center }
                    .graphicsLayer { alpha = if (elapsed.value >= coverDelay) 0f else 1f },
                contentAlignment = Alignment.Center,
            ) { Text("♫", color = Color(0xFFF5D04C), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f)) {
                GlyphLine(title, 0, spots, hideAt, { elapsed.value }, Color.White, 16f, FontWeight.Bold)
                Spacer(Modifier.size(2.dp))
                GlyphLine(artist, title.length, spots, hideAt, { elapsed.value }, Color(0xFFD6D3D1), 13f, FontWeight.Medium)
            }
        }
    }
    // Capa de vuelo: lee el progreso al dibujar, sin recomponer. Coordenadas de raíz: la capa ocupa toda la ventana.
    Canvas(Modifier.fillMaxSize()) {
        val now = elapsed.value
        val target = req.bin.center ?: return@Canvas
        glyphs.forEach { g ->
            val from = spots.chars[g.slot] ?: return@forEach
            val t = R.flightT(now, R.letterDelay(g.order))
            if (t < 0f) return@forEach
            val e = R.ease(t.coerceAtMost(1f))
            val pos = R.quadBezier(from, R.control(from, target, unit), target, e)
            val layout = measurer.measure(g.text, TextStyle(color = g.color.copy(alpha = (1f - t * .65f).coerceIn(0f, 1f)),
                fontSize = g.sizeSp.sp, fontWeight = g.weight))
            drawText(layout, topLeft = Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f))
        }
        val coverFrom = spots.cover
        val ct = R.flightT(now, coverDelay)
        if (coverFrom != null && ct >= 0f) {
            val e = R.ease(ct.coerceAtMost(1f))
            val pos = R.quadBezier(coverFrom, R.control(coverFrom, target, unit), target, e)
            val s = coverPx * (1f - e * .75f).coerceAtLeast(.2f)
            val alpha = (1f - ct * .6f).coerceIn(0f, 1f)
            drawRoundRect(Color(0xFF2A2310).copy(alpha = alpha), Offset(pos.x - s / 2f, pos.y - s / 2f), Size(s, s),
                CornerRadius(s * .2f))
            drawRoundRect(Color(0xFFE5BE3B).copy(alpha = alpha), Offset(pos.x - s / 2f, pos.y - s / 2f), Size(s, s),
                CornerRadius(s * .2f), style = Stroke(1.5f * unit))
        }
    }
}

/** Posiciones medidas en pantalla de cada letra y de la portada, para que la animación salga de ahí. */
private class CascadeSpots(slots: Int) {
    val chars = arrayOfNulls<Offset>(slots)
    var cover: Offset? = null
}

/** Una letra que volará: [slot] es su posición en el texto de título + artista, [order] su turno de salida. */
private class Glyph(val text: String, val slot: Int, val order: Int, val color: Color, val sizeSp: Float, val weight: FontWeight)

/** Una línea de texto de la tarjeta. Cada letra se mide para saber desde dónde sale, y se oculta cuando ya salió. */
@Composable private fun GlyphLine(text: String, offset: Int, spots: CascadeSpots, hideAt: FloatArray, now: () -> Float,
    color: Color, sizeSp: Float, weight: FontWeight) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        text.forEachIndexed { i, ch ->
            val slot = offset + i
            Text(
                text = if (ch == ' ') " " else ch.toString(),
                color = color, fontSize = sizeSp.sp, fontWeight = weight,
                modifier = Modifier
                    .onGloballyPositioned { spots.chars[slot] = it.boundsInRoot().center }
                    .graphicsLayer { alpha = if (hideAt[slot] >= 0f && now() >= hideAt[slot]) 0f else 1f },
            )
        }
    }
}

/** Letras sin espacios, en el orden en que salen: primero el título y luego el artista. */
private fun buildGlyphs(title: String, artist: String): List<Glyph> {
    val out = ArrayList<Glyph>()
    var order = 0
    title.forEachIndexed { i, ch -> if (!ch.isWhitespace()) out += Glyph(ch.toString(), i, order++, Color.White, 16f, FontWeight.Bold) }
    artist.forEachIndexed { i, ch ->
        if (!ch.isWhitespace()) out += Glyph(ch.toString(), title.length + i, order++, Color(0xFFD6D3D1), 13f, FontWeight.Medium)
    }
    return out
}
