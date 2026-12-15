package com.zirakusa.stone.nativeapp.feature.library.video

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.user.SongActions
import com.zirakusa.stone.nativeapp.feature.player.sheets.TagEditorSheet
import com.zirakusa.stone.nativeapp.feature.library.components.BinAnchor
import com.zirakusa.stone.nativeapp.feature.library.components.DeleteCascade
import com.zirakusa.stone.nativeapp.feature.library.components.SelectionActionBar

/** Long-press selection for video grids/lists (Videos, Shorts, Movies). */
@Stable internal class VideoSelectionState {
    var active by mutableStateOf(false)
    var ids by mutableStateOf(emptySet<String>())
    var editing by mutableStateOf<Song?>(null)
    var deleteRunning by mutableStateOf(false)
    val bin = BinAnchor()

    fun start(song: Song) { active = true; ids = setOf(song.id) }
    fun toggle(song: Song) { ids = if (song.id in ids) ids - song.id else ids + song.id }
    fun exit() { active = false; ids = emptySet() }
    fun checked(song: Song): Boolean? = if (active) song.id in ids else null
    fun editable(song: Song): Boolean = active && ids.size == 1 && song.id in ids
}

/** Click/long-click behaviour shared by every video card. */
internal fun VideoSelectionState.click(song: Song, play: () -> Unit) = if (active) toggle(song) else play()

/** Header, action bar and dialogs for the selection; place it around the video list. */
@Composable internal fun VideoSelectionDialogs(selection: VideoSelectionState, videos: List<Song>,
    onDelete: (Song) -> Unit, onTagsSaved: () -> Unit) {
    BackHandler(enabled = selection.active) { selection.exit() }
    selection.editing?.let { song ->
        TagEditorSheet(song, close = { selection.editing = null },
            saved = { selection.editing = null; selection.exit(); onTagsSaved() })
    }
    if (selection.deleteRunning) {
        val first = videos.firstOrNull { it.id in selection.ids }
        DeleteCascade(title = first?.title.orEmpty(), artist = first?.artist.orEmpty(), bin = selection.bin) {
            selection.deleteRunning = false
            videos.filter { it.id in selection.ids }.forEach(onDelete)
            selection.exit()
        }
    }
}

@Composable internal fun VideoSelectionBar(selection: VideoSelectionState, videos: List<Song>) {
    val context = LocalContext.current
    if (selection.active) SelectionActionBar(videos = true, enabled = selection.ids.isNotEmpty(),
        onAddTo = {}, onPlayNext = {},
        onShare = { runCatching { SongActions.shareMany(context, videos.filter { it.id in selection.ids }) } },
        onDelete = { selection.deleteRunning = true }, bin = selection.bin)
}
