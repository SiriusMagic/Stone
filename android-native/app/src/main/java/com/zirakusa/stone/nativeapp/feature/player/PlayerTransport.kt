package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Shuffle · previous · PLAY · next · repeat. Play is the one big accent circle; skips are smaller,
 * and shuffle/repeat sit at the ends, quiet (60 %) until they are on.
 */
@Composable internal fun PlayerTransport(state: PlaybackState, playback: PlaybackViewModel, modifier: Modifier = Modifier) {
    val on = stringResource(R.string.mode_on)
    val off = stringResource(R.string.mode_off)
    Row(modifier.fillMaxWidth().height(104.dp), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        ModeButton(Icons.Rounded.Shuffle, stringResource(R.string.shuffle), state.shuffle,
            if (state.shuffle) on else off, playback::shuffle)
        IconButton(playback::previous, Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.previous), Modifier.size(34.dp), tint = Color.White)
        }
        FilledIconButton(playback::toggle, Modifier.size(72.dp), shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = StonePalette.Yellow,
                contentColor = StonePalette.OnAccent)) {
            Icon(if (state.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                stringResource(if (state.playing) R.string.pause else R.string.play), Modifier.size(40.dp))
        }
        IconButton(playback::next, Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.next), Modifier.size(34.dp), tint = Color.White)
        }
        val repeatOne = state.repeat == StonePlayer.REPEAT_MODE_ONE
        ModeButton(if (repeatOne) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, stringResource(R.string.repeat),
            state.repeat != StonePlayer.REPEAT_MODE_OFF, stringResource(when (state.repeat) {
                StonePlayer.REPEAT_MODE_ONE -> R.string.play_mode_one
                StonePlayer.REPEAT_MODE_ALL -> R.string.play_mode_all
                else -> R.string.mode_off
            }), playback::repeat)
    }
}

/**
 * Shuffle or repeat. Meets the 48 dp touch minimum; an active mode shows both the yellow icon
 * and a dot under it, so the state does not depend on colour alone.
 */
@Composable private fun ModeButton(icon: ImageVector, label: String, active: Boolean, state: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp).semantics { stateDescription = state }) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, label, Modifier.size(24.dp),
                tint = if (active) StonePalette.Yellow else Color.White.copy(alpha = .7f))
            Box(Modifier.padding(top = 2.dp).size(4.dp).clip(CircleShape)
                .background(if (active) StonePalette.Yellow else Color.Transparent))
        }
    }
}
