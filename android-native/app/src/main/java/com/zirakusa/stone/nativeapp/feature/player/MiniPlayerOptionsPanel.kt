package com.zirakusa.stone.nativeapp.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import androidx.compose.ui.zIndex
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.feature.player.sheets.PlayerOptionExtra
import com.zirakusa.stone.nativeapp.feature.player.sheets.PlayerOptionsContent
import com.zirakusa.stone.nativeapp.feature.player.sheets.PlayerTool

/** Right-side options panel used only by the horizontal mini player. */
@Composable internal fun MiniPlayerOptionsPanel(state: PlaybackState, song: Song?, onClose: () -> Unit,
    onSelect: (PlayerTool) -> Unit, extraActions: List<PlayerOptionExtra> = emptyList(),
    immersive: Boolean = false, minWidth: Dp = 300.dp) {
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().zIndex(10f)) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .45f))
            .clickable(onClick = onClose))
        AnimatedVisibility(
            visible = true,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally(initialOffsetX = { it }) + fadeIn()
        ) {
            Surface(
                // Right panel (~40 %), never narrower than the docked player, so no edge of its
                // timeline or controls peeks out beside it.
                modifier = Modifier.fillMaxHeight().testTag("options-panel")
                    .widthIn(min = minWidth, max = maxOf(minWidth, 400.dp))
                    .fillMaxWidth(.40f)
                    .then(if (immersive) Modifier else
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))),
                shape = RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp),
                // Solid: the cover tint, never translucent, with Stone's text colour on top.
                color = rememberSongTint(song, StonePalette.Surface).copy(alpha = 1f),
                contentColor = StonePalette.Text,
                shadowElevation = 12.dp
            ) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.padding(top = 10.dp, bottom = 8.dp)
                        .width(44.dp).height(4.dp).background(Color(0x99FFFFFF), RoundedCornerShape(4.dp))
                        .align(Alignment.CenterHorizontally))
                    PlayerOptionsContent(
                        state = state,
                        song = song,
                        modifier = Modifier.weight(1f),
                        extraActions = extraActions,
                        onSelect = onSelect
                    )
                }
            }
        }
    }
}
