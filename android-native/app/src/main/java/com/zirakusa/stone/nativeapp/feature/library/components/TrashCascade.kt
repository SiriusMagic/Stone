package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.ui.components.ArtworkPlaceholder
import com.zirakusa.stone.nativeapp.ui.components.StoneArtwork
import com.zirakusa.stone.nativeapp.ui.components.StoneGlyph
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.feature.library.components.TrashCascadeRules as R

/** Dónde está la papelera en pantalla. La barra de acciones la mide; la animación la lee al empezar. */
class BinAnchor {
    var center: Offset? = null
}

/**
 * Dónde está una fila de canción en pantalla (en coordenadas de la ventana): su título, su línea de artista y su
 * portada. [titleLen] y [artistLen] son los largos de los textos completos, para repartir las letras.
 */
data class RowAnchor(val title: Rect, val titleLen: Int, val artist: Rect, val artistLen: Int, val cover: Rect)

/** Una animación pendiente. */
class CascadeRequest(val anchor: RowAnchor, val song: Song, val title: String, val artist: String, val songIds: List<String>,
    val bin: BinAnchor, val onDone: () -> Unit) {
    /** Última posición conocida de la fila: si la lista la saca de pantalla, las letras siguen desde ahí. */
    var lastKnown: RowAnchor = anchor
}

/**
 * Animaciones de borrado. Las letras salen del título real de la fila, vuelan a la papelera y la fila se oculta
 * mientras tanto. No bloquea la app: se puede navegar mientras caen las letras.
 */
class TrashCascadeState {
    // Estado observable: cuando la lista se mueve, el dibujo de las letras se actualiza solo (sin recomponer filas).
    private val rows = mutableStateMapOf<String, RowAnchor>()
    private val hidden = mutableStateMapOf<String, Boolean>()
    internal val queue = mutableStateListOf<CascadeRequest>()

    /** Cada fila avisa dónde está; `null` cuando sale de pantalla. */
    fun report(songId: String, anchor: RowAnchor?) {
        if (anchor == null) rows.remove(songId) else rows[songId] = anchor
    }

    /** Posición actual de una fila, o `null` si no está en pantalla. */
    internal fun anchorOf(songId: String): RowAnchor? = rows[songId]

    /** La fila se oculta mientras su animación está en marcha. */
    fun isHidden(songId: String): Boolean = hidden[songId] == true

    /**
     * Borra [chosen] (el primero es el que vuela). Si la papelera o la fila del primero no están en pantalla, no hay
     * animación y se borra de inmediato.
     */
    fun start(chosen: List<Song>, bin: BinAnchor, onDone: () -> Unit) {
        val first = chosen.firstOrNull()
        val anchor = first?.let { rows[it.id] }
        if (first == null || anchor == null || bin.center == null) { onDone(); return }
        val ids = chosen.map { it.id }
        ids.forEach { hidden[it] = true }
        queue.add(CascadeRequest(anchor, first, first.title, first.artist, ids, bin) {
            ids.forEach { hidden.remove(it) }
            onDone()
        })
    }
}

/** Disponible para toda la app; sin proveedor (vistas de prueba) el borrado es inmediato. */
val LocalTrashCascade = compositionLocalOf<TrashCascadeState?> { null }

/** Dibuja la animación en la raíz de la app. No consume toques: la lista de abajo sigue funcionando. */
@Composable fun TrashCascadeHost(state: TrashCascadeState) {
    val current = state.queue.firstOrNull() ?: return
    key(current) {
        CascadeOverlay(current, state, onDone = { state.queue.remove(current); current.onDone() })
    }
}

/** La animación: las letras salen del título y del artista de la fila, vuelan a la papelera; la portada cae al final. */
@Composable private fun CascadeOverlay(req: CascadeRequest, state: TrashCascadeState, onDone: () -> Unit) {
    val glyphs = remember(req) { buildGlyphs(req.title, req.artist) }
    val coverDelay = R.coverDelay(glyphs.size)
    val totalMs = R.totalMs(glyphs.size)
    val elapsed = remember(req) { Animatable(0f) }
    val finished by rememberUpdatedState(onDone)
    val measurer = rememberTextMeasurer()
    val unit = with(LocalDensity.current) { 1.dp.toPx() }
    val coverFallback = with(LocalDensity.current) { 48.dp.toPx() }

    LaunchedEffect(req) {
        elapsed.animateTo(totalMs, tween(totalMs.toInt(), easing = LinearEasing))
        finished()
    }

    // Sin fondo ni clics: los toques atraviesan la capa y llegan a la lista. Coordenadas de ventana: la capa ocupa todo.
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val now = elapsed.value
            val target = req.bin.center ?: return@Canvas
            // La posición se lee en cada cuadro: si la lista se mueve, las letras van con la fila.
            val a = state.anchorOf(req.songIds.first())?.also { req.lastKnown = it } ?: req.lastKnown
            val starts = startPoints(req.title, req.artist, a)
            // Antes de su turno cada pieza se ve en su sitio de la fila (mismo tamaño y color), y luego vuela.
            glyphs.forEach { g ->
                val from = starts[g.slot]
                val t = R.flightT(now, R.letterDelay(g.order))
                val pos: Offset
                val alpha: Float
                if (t < 0f) {
                    pos = from
                    alpha = 1f
                } else {
                    val e = R.ease(t.coerceAtMost(1f))
                    pos = R.quadBezier(from, R.control(from, target, unit), target, e)
                    alpha = (1f - t * .65f).coerceIn(0f, 1f)
                }
                val layout = measurer.measure(g.text, TextStyle(color = g.color.copy(alpha = alpha),
                    fontSize = g.sizeSp.sp, fontWeight = g.weight))
                drawText(layout, topLeft = Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f))
            }
        }
        // La portada se dibuja con la carátula real (capa aparte, sin recortes): en reposo cubre exactamente su hueco.
        CoverFlight(req, state, { elapsed.value }, coverDelay, unit, coverFallback)
    }
}

/** La carátula real de la fila: en su sitio hasta su turno; luego vuela a la papelera encogiéndose. */
@Composable private fun CoverFlight(req: CascadeRequest, state: TrashCascadeState, elapsedMs: () -> Float,
    coverDelayMs: Float, unit: Float, fallbackPx: Float) {
    val density = LocalDensity.current
    val sidePx = req.anchor.cover.width.takeIf { it > 0f } ?: fallbackPx
    val sideDp = with(density) { sidePx.toDp() }
    val shape = RoundedCornerShape(percent = 20)
    val song = req.song
    Box(Modifier.size(sideDp).graphicsLayer {
        // Se calcula en la fase de dibujo: cada cuadro se actualiza sin recomponer.
        val target = req.bin.center
        val from = (state.anchorOf(song.id) ?: req.lastKnown).cover.center
        val ct = R.flightT(elapsedMs(), coverDelayMs)
        var x = from.x
        var y = from.y
        var s = 1f
        var a = 1f
        if (target == null) a = 0f
        else if (ct >= 0f) {
            val e = R.ease(ct.coerceAtMost(1f))
            val p = R.quadBezier(from, R.control(from, target, unit), target, e)
            x = p.x
            y = p.y
            s = (1f - e * .75f).coerceAtLeast(.2f)
            a = (1f - ct * .6f).coerceIn(0f, 1f)
        }
        translationX = x - sidePx / 2f
        translationY = y - sidePx / 2f
        scaleX = s
        scaleY = s
        alpha = a
    }) {
        val art = Modifier.fillMaxSize().clip(shape)
        // Igual que la fila: los videos muestran su icono, las canciones su carátula.
        if (song.isVideo) ArtworkPlaceholder(StoneGlyph.Video.name, art, StoneGlyph.Video)
        else StoneArtwork(song.artworkSource, song.modifiedMs, art, seed = song.title.ifBlank { song.id })
    }
}

/** Una letra que volará: [slot] es su posición en título + artista, [order] su turno de salida. */
private class Glyph(val text: String, val slot: Int, val order: Int, val color: Color, val sizeSp: Float, val weight: FontWeight)

/** Letras sin espacios, en el orden en que salen: primero el título y luego el artista. */
private fun buildGlyphs(title: String, artist: String): List<Glyph> {
    val out = ArrayList<Glyph>()
    var order = 0
    // Mismos tamaños y colores que LibrarySongRow, para que la letra quede igual que el texto de la fila.
    title.forEachIndexed { i, ch -> if (!ch.isWhitespace()) out += Glyph(ch.toString(), i, order++, Color.White, 15f, FontWeight.Bold) }
    artist.forEachIndexed { i, ch ->
        if (!ch.isWhitespace()) out += Glyph(ch.toString(), title.length + i, order++, StonePalette.SongSubtitle, 12f, FontWeight.Medium)
    }
    return out
}

/** Punto de salida de cada letra: reparte cada texto sobre el ancho medido de su fila. */
private fun startPoints(title: String, artist: String, a: RowAnchor): Array<Offset> {
    val slots = title.length + artist.length
    return Array(slots) { slot ->
        if (slot < title.length) charCenter(a.title, slot, a.titleLen.coerceAtLeast(title.length))
        else charCenter(a.artist, slot - title.length, a.artistLen.coerceAtLeast(artist.length))
    }
}

private fun charCenter(rect: Rect, index: Int, length: Int): Offset =
    Offset(rect.left + (index + .5f) * rect.width / length.coerceAtLeast(1), rect.center.y)
