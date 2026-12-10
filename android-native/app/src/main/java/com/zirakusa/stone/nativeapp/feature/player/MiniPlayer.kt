package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.data.library.artwork.ArtworkLoader
import com.zirakusa.stone.nativeapp.ui.components.*
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import kotlinx.coroutines.delay
import androidx.compose.runtime.produceState
import kotlin.math.abs

@Composable fun MiniPlayer(state: PlaybackState, open: () -> Unit, toggle: () -> Unit,
    modifier: Modifier = Modifier,
    song: Song? = null, previous: () -> Unit = {}, next: () -> Unit = {},
    onPlayMode: (() -> Unit)? = null, progress: () -> Float = { 0f }, onSwipeUp: () -> Unit = {}) {
    if (state.queue.isEmpty()) return
    val context = LocalContext.current.applicationContext
    var videoFrame by remember(song?.uri, song?.modifiedMs) { mutableStateOf<ArtworkLoader.VideoFrame?>(null) }
    // The transient "solo audio" action must not make a video look like a video again
    // merely because its file extension is still .mp4/.mkv.
    val hasVideoSource = song?.isVideo == true
    LaunchedEffect(song?.uri, song?.modifiedMs, hasVideoSource) {
        videoFrame = if (hasVideoSource) ArtworkLoader.loadVideoFrame(context, song!!.uri, song.modifiedMs) else null
    }
    // Floating card: off the edges, cover colour fading into the card, a 2 dp progress line at the bottom.
    val tint = rememberSongTint(song, StonePalette.Yellow.copy(alpha = .16f).compositeOver(StonePalette.Surface))
    val shape = RoundedCornerShape(20.dp)
    Surface(modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
        .shadow(16.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
        .pointerInput(state.currentId) { detectMiniPlayerSwipe(previous, next, onSwipeUp) }
        .clickable(onClick = open),
        shape = shape, color = StonePalette.Surface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = .07f))) {
        Box(Modifier.background(Brush.horizontalGradient(listOf(tint,
            tint.copy(alpha = .6f).compositeOver(StonePalette.Surface))))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val roundCover = song?.isVideo != true && StoneLook.artworkShape in setOf("round", "round_spin")
            Box(Modifier.size(50.dp).clip(if (roundCover) CircleShape else RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                if (hasVideoSource && videoFrame?.bitmap != null) {
                    Image(videoFrame!!.bitmap!!.asImageBitmap(), null, Modifier.fillMaxSize(),
                        contentScale = if (videoFrame!!.height > videoFrame!!.width) ContentScale.Fit else ContentScale.Crop)
                } else if (song != null && StoneLook.artworkShape in setOf("round", "round_spin"))
                    PlayerArtwork(song, StoneLook.artworkShape, state.playing, Modifier.fillMaxSize())
                else StoneArtwork(song?.artworkSource, song?.modifiedMs ?: 0, Modifier.fillMaxSize(),
                    seed = song?.title ?: state.title)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(state.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = 0.sp)
                // Artist, then album, before the state words: a line of real info, not an empty hint.
                val artist = state.artist.ifBlank { song?.artist.orEmpty() }
                val detail = artist.ifBlank { song?.album.orEmpty() }
                Text(detail.ifBlank { stringResource(if (state.playing) R.string.now_playing else R.string.tap_to_play) },
                    Modifier.padding(top = 2.dp), color = Color.White.copy(alpha = .7f), fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, letterSpacing = 0.sp)
            }
            // Play mode: repeat all → repeat one → shuffle; the icon shows the current one.
            if (onPlayMode != null) IconButton(onClick = onPlayMode) {
                val (icon, label) = when {
                    state.shuffle -> Icons.Rounded.Shuffle to R.string.play_mode_shuffle
                    state.repeat == StonePlayer.REPEAT_MODE_ONE -> Icons.Rounded.RepeatOne to R.string.play_mode_one
                    else -> Icons.Rounded.Repeat to R.string.play_mode_all
                }
                Icon(icon, stringResource(label), tint = Color.White.copy(alpha = .85f))
            }
            // The main action wears the accent.
            StoneIconButton(if (state.playing) StoneGlyph.Pause else StoneGlyph.Play,
                stringResource(if (state.playing) R.string.pause else R.string.play), toggle,
                Modifier.padding(start = 2.dp).clip(CircleShape).background(StonePalette.Yellow),
                tint = StonePalette.OnAccent)
        }
        val fraction by produceState(progress(), state.playing, state.currentId) {
            value = progress()
            while (state.playing) { delay(500); value = progress() }
        }
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .14f))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(StonePalette.Yellow))
        }
        }
    }
}

private suspend fun PointerInputScope.detectMiniPlayerSwipe(onPrevious: () -> Unit,
    onNext: () -> Unit, onUp: () -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var totalX = 0f
        var totalY = 0f
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: break
            if (!change.pressed || change.isConsumed) break
            val delta = change.positionChange()
            totalX += delta.x
            totalY += delta.y
            if (maxOf(abs(totalX), abs(totalY)) > viewConfiguration.touchSlop) {
                // Upwards opens "Recomendaciones para ti"; downwards is left to the screen.
                if (abs(totalY) > abs(totalX)) {
                    if (totalY > 0f) break
                    if (-totalY >= maxOf(viewConfiguration.touchSlop * 2.5f, density * 48f)) { change.consume(); onUp(); break }
                    continue
                }
                if (abs(totalX) >= maxOf(viewConfiguration.touchSlop * 2.5f, density * 48f)) {
                    change.consume()
                    if (totalX < 0f) onNext() else onPrevious()
                    break
                }
            }
        }
    }
}
