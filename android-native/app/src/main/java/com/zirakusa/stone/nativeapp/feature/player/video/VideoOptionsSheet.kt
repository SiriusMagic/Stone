package com.zirakusa.stone.nativeapp.feature.player.video

import androidx.compose.foundation.background
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import com.zirakusa.stone.nativeapp.data.library.scan.MediaTech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.video.formatVideoDuration
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.feature.player.sheets.PlayerTool

private val PanelColor = Color(0xFF0E0D12)

/**
 * Video ⋮ menu. Portrait: bottom sheet. Landscape: right side panel so the video stays
 * visible on the left. Items: floating window, scale, repeat,
 * playlist, information (tag editor) and delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun VideoOptionsSheet(state: PlaybackState, song: Song, playback: PlaybackViewModel,
    landscape: Boolean, videoScale: VideoScale?, onVideoScaleChange: (VideoScale) -> Unit,
    onSelect: (PlayerTool) -> Unit, onClose: () -> Unit) {
    val player = playback.player()
    val content: @Composable () -> Unit = {
        VideoOptionsContent(state, song, player, videoScale, onVideoScaleChange, onSelect)
    }
    if (landscape) {
        Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false)) {
            ImmersiveWindowEffect()
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight().clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
                    contentAlignment = Alignment.CenterEnd) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color(0x99FFFFFF), modifier = Modifier.size(40.dp))
                }
                Box(Modifier.fillMaxHeight().widthIn(min = 300.dp, max = 400.dp).fillMaxWidth(.40f).background(PanelColor)
                    .windowInsetsPadding(WindowInsets.displayCutout)) { content() }
            }
        }
    } else {
        ModalBottomSheet(onDismissRequest = onClose, containerColor = PanelColor) {
            ImmersiveWindowEffect()
            content()
        }
    }
}

@Composable private fun VideoOptionsContent(state: PlaybackState, song: Song, player: StonePlayer?,
    videoScale: VideoScale?, onVideoScaleChange: (VideoScale) -> Unit, onSelect: (PlayerTool) -> Unit) {
    val height = player?.videoSize?.height ?: 0
    val context = LocalContext.current
    var advanced by rememberSaveable(song.id) { mutableStateOf(false) }
    // Los datos técnicos se leen del archivo solo al abrir «Avanzado», fuera del hilo principal.
    val tags by produceState<Map<String, String>?>(null, song.uri, advanced) {
        if (advanced && value == null) value = withContext(Dispatchers.IO) {
            runCatching { Mmpt2Songs(context).info(song.uri.toUri())?.tags }.getOrNull() ?: MediaTech.read(context, song.uri.toUri())
        }
    }
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 24.dp, end = 16.dp, bottom = 28.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = Color.White)
                    Text(listOfNotNull(height.takeIf { it > 0 }?.let { "${it}P" },
                        formatVideoDuration(song.durationMs)).joinToString(" | "),
                        color = StonePalette.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                }
                IconButton(onClick = { onSelect(PlayerTool.Share) }) {
                    Icon(Icons.Default.Share, stringResource(R.string.share), tint = Color.White)
                }
            }
            HorizontalDivider(color = StonePalette.Border)
        }
        if (videoScale != null) item {
            OptionRow(Icons.Default.AspectRatio, stringResource(R.string.video_scale_toggle), scaleLabel(videoScale)) {
                onVideoScaleChange(videoScale.next())
            }
        }
        item {
            OptionRow(Icons.Default.Repeat, stringResource(R.string.play_mode), stringResource(when (state.repeat) {
                StonePlayer.REPEAT_MODE_ONE -> R.string.repeat_one
                StonePlayer.REPEAT_MODE_ALL -> R.string.repeat_all
                else -> R.string.repeat_off
            })) { player?.let { it.repeatMode = (it.repeatMode + 1) % 3 } }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 6.dp), color = StonePalette.Border) }
        item { OptionRow(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.add_to_playlist)) { onSelect(PlayerTool.Playlist) } }
        item { OptionRow(Icons.Default.Edit, stringResource(R.string.information)) { onSelect(PlayerTool.Tags) } }
        item { OptionRow(Icons.Default.Delete, stringResource(R.string.delete)) { onSelect(PlayerTool.Delete) } }
        item { OptionRow(Icons.Default.Info, stringResource(R.string.advanced_info)) { advanced = !advanced } }
        if (advanced) item { AdvancedPanel(tags) }
    }
}

/** Datos técnicos del archivo: códec, perfil, color, cuadros por segundo, sonido, capítulos, cámara y ubicación. */
@Composable private fun AdvancedPanel(tags: Map<String, String>?) {
    Column(Modifier.fillMaxWidth().padding(start = 42.dp, bottom = 8.dp)) {
        when {
            tags == null -> Text(stringResource(R.string.advanced_loading), color = StonePalette.Muted, fontSize = 13.sp)
            tags.isEmpty() -> Text(stringResource(R.string.advanced_none), color = StonePalette.Muted, fontSize = 13.sp)
            else -> ADVANCED_KEYS.forEach { (key, label) ->
                tags[key]?.takeIf { it.isNotBlank() }?.let { TechRow(stringResource(label), it) }
            }
        }
    }
}

private val ADVANCED_KEYS = listOf(
    "VIDEO_CODEC" to R.string.tech_video_codec, "PROFILE" to R.string.tech_profile, "COLOR" to R.string.tech_color,
    "FPS" to R.string.tech_fps, "AUDIO_CODEC" to R.string.tech_audio_codec, "CHANNELS" to R.string.tech_channels,
    "SAMPLE_RATE" to R.string.tech_sample_rate, "AUDIO_BITRATE" to R.string.tech_audio_bitrate,
    "CHAPTERS" to R.string.tech_chapters, "CAMERA" to R.string.tech_camera, "LOCATION" to R.string.tech_location,
    "LANGUAGE" to R.string.tech_language, "DATE" to R.string.tech_date,
)

@Composable private fun TechRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
        Text(label, Modifier.weight(.42f).padding(end = 8.dp), color = StonePalette.Muted, fontSize = 13.sp)
        Text(value, Modifier.weight(.58f), color = Color.White, fontSize = 14.sp)
    }
}

@Composable private fun OptionRow(icon: ImageVector, label: String, value: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color(0xFFCFCBD6), modifier = Modifier.size(24.dp))
        Text(label, Modifier.weight(1f).padding(horizontal = 18.dp), color = Color.White, fontSize = 16.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        value?.let { Text(it, color = StonePalette.Muted, fontSize = 14.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp)) }
    }
}

@Composable private fun scaleLabel(scale: VideoScale): String = when (scale) {
    VideoScale.AUTO -> stringResource(R.string.video_scale_short_auto)
    VideoScale.FIT -> stringResource(R.string.video_scale_short_fit)
    VideoScale.ZOOM -> stringResource(R.string.video_scale_short_zoom)
    VideoScale.FILL -> stringResource(R.string.video_scale_short_fill)
    // Ratios read the same in every language.
    VideoScale.WIDE, VideoScale.CLASSIC -> scale.key
}
