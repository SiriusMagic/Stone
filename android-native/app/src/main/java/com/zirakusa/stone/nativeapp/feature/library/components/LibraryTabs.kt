package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.components.*
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

enum class LibraryTab(val label: Int) {
    Videos(R.string.videos), Songs(R.string.songs),
    Playlists(R.string.playlists), Folders(R.string.folders), Artists(R.string.artists), Albums(R.string.albums), Genres(R.string.genres);

    val isVideo: Boolean get() = this == Videos

    /** Videos holds every video; the other tabs every song. */
    fun accepts(song: com.zirakusa.stone.core.Song): Boolean = if (this == Videos) song.isVideo else !song.isVideo
}

@Composable fun LibraryTabs(selected: LibraryTab, landscape: Boolean = false, onSelect: (LibraryTab) -> Unit) {
    val scroll = rememberScrollState()
    // Edges fade where more tabs wait, so no chip ends in a hard cut through its letters.
    Row(Modifier.padding(top = if (landscape) 0.dp else 6.dp).height(if (landscape) 48.dp else 56.dp).fillMaxWidth()
        .fadingEdges(scroll).horizontalScroll(scroll).selectableGroup().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LibraryTab.entries.forEach { tab ->
            val active = tab == selected
            // The active tab wears the one accent, like every other active control.
            val color by animateColorAsState(if (active) StonePalette.Yellow else StonePalette.Chip, tween(160),
                label = "tab-fill")
            val activeText = StonePalette.OnAccent
            Row(Modifier.height(36.dp).widthIn(min = 78.dp).clip(CircleShape).background(color)
                .border(1.dp, if (active) color else StonePalette.Border, CircleShape)
                .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                .semantics(mergeDescendants = true) { selectedSemantics = active }
                .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (tab.isVideo) StoneIcon(StoneGlyph.Video,
                    color = if (active) activeText else StonePalette.Muted, size = 16)
                Text(stringResource(tab.label), modifier = Modifier
                    .selectable(active, role = Role.Tab, onClick = { onSelect(tab) })
                    .semantics { selectedSemantics = active },
                    color = if (active) activeText else StonePalette.Secondary,
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
            }
            // Small divider between videos and the music tabs.
            if (tab == LibraryTab.Videos) Box(Modifier.width(1.5.dp).height(22.dp).background(StonePalette.Muted.copy(alpha = .6f)))
        }
    }
}

/** Fades the start/end of a horizontal scroller when there is more content beyond that edge. */
private fun Modifier.fadingEdges(scroll: ScrollState, width: Dp = 28.dp) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val f = (width.toPx() / size.width).coerceIn(0f, .5f)
        val start = if (scroll.value > 0) Color.Transparent else Color.Black
        val end = if (scroll.value < scroll.maxValue) Color.Transparent else Color.Black
        drawRect(Brush.horizontalGradient(0f to start, f to Color.Black, 1f - f to Color.Black, 1f to end),
            blendMode = BlendMode.DstIn)
    }
