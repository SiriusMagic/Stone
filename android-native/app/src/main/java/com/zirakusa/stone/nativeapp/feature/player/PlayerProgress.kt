package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable fun rememberPlayerProgress(state: PlaybackState, playback: PlaybackViewModel): Pair<Long, Long> {
    var progress by remember { mutableStateOf(0L to 0L) }
    val owner = LocalLifecycleOwner.current
    val player = playback.player()
    DisposableEffect(player, owner) {
        val listener = object : StonePlayer.Listener {
            override fun onEvents(player: StonePlayer, events: StonePlayer.Events) {
                if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) progress = playback.progress()
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    LaunchedEffect(owner, state.playing, state.currentId) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                progress = playback.progress()
                if (!state.playing) break
                // A quarter-second cadence follows timed lyrics smoothly while
                // keeping a single lightweight UI coroutine.
                delay(250)
            }
        }
    }
    return progress
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PlayerProgress(progress: Pair<Long, Long>, playback: PlaybackViewModel,
    onVerticalDrag: ((Float) -> Unit)? = null,
    /** Where the thumb is while it is dragged (ms), then null: the video timeline shows a frame there. */
    onScrub: ((Long?) -> Unit)? = null) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val label = stringResource(R.string.seek)
    val verticalGesture = if (onVerticalDrag == null) Modifier else Modifier.pointerInput(onVerticalDrag) {
        detectVerticalDragGestures { change, dragAmount ->
            change.consume()
            onVerticalDrag(dragAmount)
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsDraggedAsState()
    val touched by interaction.collectIsPressedAsState()
    // Thin rounded track with a 4 dp gap around a soft round thumb that grows while it is held.
    val thumb by animateDpAsState(if (pressed || touched || dragging != null) 20.dp else 14.dp, label = "seek-thumb")
    val colors = SliderDefaults.colors(thumbColor = StonePalette.Yellow, activeTrackColor = StonePalette.Yellow,
        inactiveTrackColor = Color.White.copy(alpha = .18f), disabledInactiveTrackColor = Color.White.copy(alpha = .1f))
    Slider(value = dragging ?: progress.first.toFloat().coerceAtMost(progress.second.toFloat()),
        onValueChange = { dragging = it; onScrub?.invoke(it.toLong()) }, valueRange = 0f..progress.second.toFloat().coerceAtLeast(1f),
        enabled = progress.second > 0,
        onValueChangeFinished = {
            dragging?.let { playback.seek(it.toLong()) }
            dragging = null
            onScrub?.invoke(null)
        }, modifier = verticalGesture.heightIn(min = 48.dp).semantics { contentDescription = label },
        colors = colors, interactionSource = interaction,
        thumb = {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(thumb).shadow(2.dp, CircleShape).background(StonePalette.Yellow, CircleShape))
            }
        },
        track = { sliderState ->
            SliderDefaults.Track(sliderState, Modifier.height(5.dp), colors = colors, thumbTrackGapSize = 4.dp)
        })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val time = Color.White.copy(alpha = .75f)
        // While dragging, the left time shows where the seek will land, in the accent colour.
        val dragTime = dragging
        Text(duration(dragTime?.toLong() ?: progress.first), color = if (dragTime != null) StonePalette.Yellow else time,
            fontSize = 13.sp, fontWeight = if (dragTime != null) FontWeight.Bold else FontWeight.Normal)
        Text(duration(progress.second), color = time, fontSize = 13.sp)
    }
}

fun duration(ms: Long): String = "%d:%02d".format(java.util.Locale.ROOT, ms / 60000, (ms / 1000) % 60)
