package com.zirakusa.stone.nativeapp.feature.player.sheets

import android.widget.Toast
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.zirakusa.stone.nativeapp.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.user.SongActions
import com.zirakusa.stone.nativeapp.data.library.user.StonePlaylist
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.feature.player.lyrics.LyricsSheet
import com.zirakusa.stone.nativeapp.feature.player.rememberSongTint
import com.zirakusa.stone.nativeapp.feature.player.video.VideoOptionsSheet
import com.zirakusa.stone.nativeapp.feature.player.video.VideoScale

/** Shared by the full player and the home dock; only the visible presentation owns this host. */
@Composable internal fun PlayerSheetsHost(sheets: PlayerSheetsState, state: PlaybackState,
    song: Song?, playback: PlaybackViewModel, progress: Pair<Long, Long>,
    playlists: List<StonePlaylist>, onCreatePlaylist: (String) -> Unit,
    onAddToPlaylist: (String, Song) -> Unit, onDelete: (Song) -> Unit,
    onMetadataChanged: () -> Unit, onEditComplete: () -> Unit = {},
    extraActions: List<PlayerOptionExtra> = emptyList(),
    videoScale: VideoScale? = null, onVideoScaleChange: (VideoScale) -> Unit = {},
    onHide: (Song) -> Unit = {}, onSaveQueue: ((String, List<String>) -> Unit)? = null) {
    val context = LocalContext.current
    val hiddenDone = stringResource(R.string.hidden_done)
    val targetSong = sheets.actionSong ?: sheets.optionsSong ?: song
    val tint = rememberSongTint(song)
    val queueSaved = stringResource(R.string.queue_saved)
    if (sheets.queueVisible) QueueSheet(state, playback, tint, onSaveQueue?.let { save -> { name: String, ids: List<String> ->
        save(name, ids); Toast.makeText(context, queueSaved, Toast.LENGTH_SHORT).show()
    } }) { sheets.queueVisible = false }
    if (sheets.lyricsVisible && song != null) LyricsSheet(song, state, playback, progress) { sheets.lyricsVisible = false }
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val videoMenu = targetSong?.isVideo == true && targetSong.id != AudioOnlySelection.id
    if (sheets.optionsVisible && !sheets.optionsSidePanel && videoMenu) VideoOptionsSheet(
        state, targetSong, playback, landscape = window.width > window.height,
        videoScale = videoScale, onVideoScaleChange = onVideoScaleChange,
        onSelect = { selected ->
            val selectedSong = sheets.actionSong ?: sheets.optionsSong ?: song
            sheets.optionsVisible = false
            sheets.optionsSong = null
            selectPlayerTool(context, sheets, selected, selectedSong, playback)
        },
        onClose = { sheets.optionsVisible = false; sheets.optionsSong = null })
    else if (sheets.optionsVisible && !sheets.optionsSidePanel) PlayerOptionsSheet(
        state = state,
        song = targetSong,
        extraActions = extraActions,
        tint = tint,
        onClose = {
            sheets.optionsVisible = false
            sheets.optionsSong = null
        },
        onSelect = { selected ->
            val selectedSong = sheets.actionSong ?: sheets.optionsSong ?: song
            sheets.optionsVisible = false
            sheets.optionsSong = null
            selectPlayerTool(context, sheets, selected, selectedSong, playback)
        }
    )
    val close = { sheets.tool = null; sheets.actionSong = null }
    val edited = { sheets.tool = null; sheets.actionSong = null; onMetadataChanged(); onEditComplete() }
    when (sheets.tool) {
        PlayerTool.Speed -> SpeedSheet(state, playback, close)
        PlayerTool.Equalizer -> EqualizerSheet(state, playback, progress, song = targetSong, close = close)
        PlayerTool.Sleep -> SleepSheet(state, playback, close)
        PlayerTool.Tags -> targetSong?.let { TagEditorSheet(it, close = close, saved = edited) }
        PlayerTool.Ringtone -> targetSong?.let { RingtoneSheet(it, close) }
        PlayerTool.Playlist -> targetSong?.let { PlaylistPickerSheet(it, playlists, onCreatePlaylist, onAddToPlaylist, close) }
        PlayerTool.Hide -> LaunchedEffect(targetSong?.id) {
            targetSong?.let {
                playback.remove(it.id); onHide(it)
                Toast.makeText(context, hiddenDone, Toast.LENGTH_SHORT).show()
            }
            close(); onEditComplete()
        }
        PlayerTool.Delete -> ConfirmSongAction({
            targetSong?.let { playback.remove(it.id); onDelete(it) }; close(); onEditComplete()
        }, close)
        else -> Unit
    }
}

/** Keeps option actions identical whether they came from a sheet or the horizontal side panel. */
internal fun selectPlayerTool(context: Context, sheets: PlayerSheetsState, selected: PlayerTool,
    song: Song?, playback: PlaybackViewModel) {
    sheets.actionSong = song
    when (selected) {
        PlayerTool.Share -> {
            song?.let { runCatching { SongActions.share(context, it.uri, it.title) }
                .onFailure { error -> Toast.makeText(context, error.message, Toast.LENGTH_LONG).show() } }
            sheets.actionSong = null
        }
        PlayerTool.Together -> {
            com.zirakusa.stone.nativeapp.playback.together.Together.sheet = true
            sheets.actionSong = null
        }
        else -> sheets.tool = selected
    }
}
