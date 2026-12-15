@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.player.rememberSongTint
import com.zirakusa.stone.nativeapp.ui.components.*
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Songs sit straight on the background; only the one playing gets a card, tinted with its cover's
 * colour so the list follows what is sounding.
 */
@Composable fun LibrarySongRow(song: Song, current: Boolean, enabled: Boolean,
    compact: Boolean = false, onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null, checked: Boolean? = null, play: () -> Unit) {
    val hasLyrics = com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsIndex.has(song)
    val cascade = LocalTrashCascade.current
    val spots = remember(song.id) { RowSpots() }
    DisposableEffect(song.id) { onDispose { cascade?.report(song.id, null) } }
    val subtitle = if (song.isVideo) "${song.folder} · ${stringResource(R.string.video_media)}"
        else if (compact) song.artist else "${song.artist} - ${song.album}"
    fun report() = cascade?.report(song.id, spots.anchor(song.title, song.artist, subtitle))
    val rowShape = RoundedCornerShape(16.dp)
    // Al seleccionar, la fila marcada se vuelve tarjeta (la que suena conserva su color).
    val card = when {
        current -> Modifier.clip(rowShape).background(playingBrush(song))
        checked == true -> Modifier.clip(rowShape).background(StonePalette.Surface)
        else -> Modifier.clip(rowShape)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp).then(card)
        // Con la animación de borrado en marcha, la fila se oculta: sus letras son las que vuelan.
        .graphicsLayer { alpha = if (cascade?.isHidden(song.id) == true) 0f else 1f }
        .combinedClickable(enabled = enabled || onLongClick != null, onLongClick = onLongClick,
            onClick = { if (enabled) play() })
        .padding(horizontal = 8.dp, vertical = if (compact) 6.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)) {
        Box(Modifier.onGloballyPositioned { spots.cover = it.boundsInRoot(); report() }) {
            if (song.isVideo) LibraryCover(glyph = StoneGlyph.Video, compact = compact, checked = checked)
            else LibraryCover(song = song, compact = compact, checked = checked)
        }
        Column(Modifier.weight(1f)) {
            // The badge follows the title, so every subtitle starts at the same place.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(song.title, Modifier.weight(1f, fill = false).onGloballyPositioned { spots.title = it.boundsInRoot(); report() },
                    color = Color.White,
                    fontSize = if (compact) 14.sp else 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = 0.sp)
                if (hasLyrics) LyricsBadge(Modifier.padding(start = 8.dp))
            }
            Text(subtitle,
                Modifier.padding(top = 2.dp).onGloballyPositioned { spots.artist = it.boundsInRoot(); report() },
                color = StonePalette.SongSubtitle, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, letterSpacing = 0.sp)
        }
        trailing?.invoke()
    }
}

/** Small "LETRAS" badge: translucent fill, no outline, small caps. */
@Composable fun LyricsBadge(modifier: Modifier = Modifier) {
    Text(stringResource(R.string.lyrics_badge), modifier.clip(RoundedCornerShape(4.dp))
        .background(StonePalette.Badge).padding(horizontal = 5.dp, vertical = 1.dp),
        color = Color.White.copy(alpha = .82f), fontSize = 9.sp, lineHeight = 12.sp,
        fontWeight = FontWeight.Bold, letterSpacing = .6.sp, maxLines = 1)
}

/** Cover colour fading into the card colour; the accent stands in while there is no cover. */
@Composable internal fun playingBrush(song: Song?): Brush {
    val fallback = StonePalette.Yellow.copy(alpha = .16f).compositeOver(StonePalette.Surface)
    val tint = rememberSongTint(song, fallback)
    return Brush.horizontalGradient(listOf(tint, tint.copy(alpha = .55f).compositeOver(StonePalette.Surface)))
}

/**
 * Carátula de una fila. [checked] (al seleccionar): la esquina abraza un check a la medida de la carátula
 * ([SelectionHug.List] o [SelectionHug.ListCompact]); null, sin selección.
 */
@Composable fun LibraryCover(song: Song? = null, glyph: StoneGlyph = StoneGlyph.Note, compact: Boolean = false,
    checked: Boolean? = null) {
    val side = if (compact) 44.dp else 52.dp
    if (checked != null) {
        SelectableCard(checked, if (compact) 10.dp else 12.dp, highlighted = false, Modifier.size(side),
            hug = if (compact) SelectionHug.ListCompact else SelectionHug.List, edgeWidth = 1.2.dp) {
            CoverArt(song, glyph, Modifier.fillMaxSize())
        }
        return
    }
    val shape = RoundedCornerShape(if (compact) 10.dp else 12.dp)
    CoverArt(song, glyph, Modifier.size(side).clip(shape))
}

@Composable private fun CoverArt(song: Song?, glyph: StoneGlyph, modifier: Modifier) {
    if (song != null) StoneArtwork(song.artworkSource, song.modifiedMs, modifier, seed = song.title.ifBlank { song.id })
    else ArtworkPlaceholder(glyph.name, modifier, glyph)
}

/** Posiciones medidas de una fila: título, línea de subtítulo y portada. No recomponen: solo se guardan. */
private class RowSpots {
    var title: Rect? = null
    var artist: Rect? = null
    var cover: Rect? = null
    fun anchor(title: String, artist: String, subtitle: String): RowAnchor? {
        val t = this.title ?: return null
        val a = this.artist ?: return null
        val c = cover ?: return null
        return RowAnchor(t, title.length, a, subtitle.length, c)
    }
}
