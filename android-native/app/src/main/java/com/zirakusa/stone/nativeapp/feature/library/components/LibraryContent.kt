package com.zirakusa.stone.nativeapp.feature.library.components

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.GenreOrder
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.LibraryViewState
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.LibraryState
import com.zirakusa.stone.nativeapp.ui.components.*
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.feature.library.video.VideoLibraryContent
import com.zirakusa.stone.nativeapp.feature.library.video.VideoLibraryLayout

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LibraryContent(state: LibraryState, songs: List<Song>, tab: LibraryTab,
    collection: String?, select: (String?) -> Unit, searching: Boolean, canPlay: Boolean,
    currentId: String, onPlay: (Song, List<Song>) -> Unit, onFolder: () -> Unit,
    modifier: Modifier = Modifier, playlistActions: PlaylistActions = PlaylistActions(),
    onRemoveFromPlaylist: (String, Song) -> Unit = { _, _ -> },
    onDelete: (Song) -> Unit = {}, onAudioOnly: (Song) -> Unit = {},
    onOpenFolders: () -> Unit = {}, compact: Boolean = false, onSort: (() -> Unit)? = null,
    onVideoOptions: (Song) -> Unit = {},
    videoLibraryLayout: VideoLibraryLayout = VideoLibraryLayout.GRID,
    onVideoLibraryLayoutChange: (VideoLibraryLayout) -> Unit = {},
    onSetPlaylistCover: (String, Uri) -> Unit = { _, _ -> },
    onRestorePlaylistCover: (String) -> Unit = {},
    selectionActions: LibrarySelectionActions = LibrarySelectionActions()) {
    if (tab == LibraryTab.Playlists) {
        PlaylistLibrary(state, collection, select, canPlay, currentId, onPlay, modifier,
            playlistActions, onRemoveFromPlaylist, compact,
            onSetPlaylistCover, onRestorePlaylistCover)
        return
    }
    val noGenre = stringResource(R.string.genre_unknown)
    val groupKey: (Song) -> String = when (tab) {
        LibraryTab.Folders -> { song -> song.folder }
        LibraryTab.Artists -> { song -> song.artist }
        LibraryTab.Albums -> { song -> song.album }
        LibraryTab.Genres -> { song -> GenreOrder.of(song.genre, noGenre) }
        else -> { _ -> "" }
    }
    val grouped = tab in listOf(LibraryTab.Folders, LibraryTab.Artists, LibraryTab.Albums, LibraryTab.Genres)
    val mediaSongs = songs.filter(tab::accepts)
    if (tab.isVideo) {
        VideoLibraryContent(mediaSongs, state, currentId, modifier, onPlay, onFolder,
            compact, videoLibraryLayout, onVideoLibraryLayoutChange, onVideoOptions, onDelete, selectionActions.onTagsSaved)
        return
    }
    val visible = if (collection != null) mediaSongs.filter { groupKey(it) == collection } else mediaSongs
    val songLayout = VideoLibraryLayout.fromKey(StoneLook.songLayout)
    val dense = compact || songLayout == VideoLibraryLayout.COMPACT
    var managing by remember(collection) { mutableStateOf(false) }
    var selectedIds by remember(collection) { mutableStateOf<Set<String>>(emptySet()) }
    var menuVisible by remember(collection) { mutableStateOf(false) }
    var deleteConfirmVisible by remember(collection) { mutableStateOf(false) }
    var pickPlaylist by remember { mutableStateOf(false) }
    var tagSong by remember { mutableStateOf<Song?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.activity.compose.BackHandler(enabled = managing) { managing = false; selectedIds = emptySet() }
    Column(modifier.fillMaxWidth()) {
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("library-list"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
        run {
            if (!compact && tab == LibraryTab.Songs && collection == null) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.song_count, visible.size, visible.size), Modifier.weight(1f),
                        color = StonePalette.SongSubtitle, fontSize = 15.sp)
                    // Three thumb-sized actions: folders (add / browse), sort, and the layout toggle.
                    FolderMenuButton(state.scanning, onFolder, onOpenFolders)
                    if (onSort != null) StoneIconButton(StoneGlyph.Sort, stringResource(R.string.sort), onSort)
                    LayoutSelector(songLayout, { StoneLook.chooseSongLayout(it.key) })
                }
            }
            if (!compact && tab == LibraryTab.Folders && collection == null) item {
                // Same header as Songs: count + add-folder icon at the start of the section.
                val folderCount = remember(mediaSongs) { mediaSongs.mapTo(HashSet(), groupKey).size }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.folder_count, folderCount, folderCount), Modifier.weight(1f),
                        color = StonePalette.SongSubtitle, fontSize = 15.sp)
                    IconButton(onClick = onFolder, enabled = !state.scanning) {
                        Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.choose_folder))
                    }
                }
            }
            if (managing) item {
                SelectionHeader(selectedIds.size, visible.size, onExit = { managing = false; selectedIds = emptySet() },
                    onToggleAll = {
                        selectedIds = if (selectedIds.size == visible.size) emptySet() else visible.map { it.id }.toSet()
                    })
            } else if (collection != null) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StoneIconButton(StoneGlyph.Back, stringResource(R.string.back), { select(null) })
                    Text(collection, Modifier.weight(1f))
                    IconButton(onClick = { menuVisible = true }) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.more_options))
                    }
                }
            }
            // Nothing to list: the silhouette of the songs while Stone is still reading them, else say why it is empty.
            if (visible.isEmpty()) item {
                when {
                    searching && state.scanning -> Unit
                    searching -> LibraryNoResults()
                    state.loading || state.scanning || state.loadingMotor -> StoneSkeletonList(rows = 7, avatar = 52.dp,
                        avatarShape = RoundedCornerShape(12.dp))
                    else -> LibraryEmptyState(videos = tab.isVideo, onFolder = onFolder)
                }
            }
            if (tab == LibraryTab.Genres && collection == null && !managing) {
                val genres = GenreOrder.sort(mediaSongs.groupBy(groupKey).toList(), LibraryViewState.genreBy,
                    LibraryViewState.genreDescending, noGenre)
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(pluralStringResource(R.plurals.genre_count, genres.size, genres.size),
                            Modifier.weight(1f).padding(vertical = 6.dp), color = StonePalette.SongSubtitle, fontSize = 15.sp)
                        GenreSortButton()
                    }
                }
                items(genres.chunked(2), key = { it.first().first }) { pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { (name, tracks) -> GenreCard(name, tracks, Modifier.weight(1f)) { select(name) } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else if (grouped && collection == null && !managing) {
                items(mediaSongs.groupBy(groupKey).toList(), key = { it.first }) { (name, tracks) ->
                    if (tab == LibraryTab.Albums) {
                        AlbumCard(name, tracks) { select(name) }
                    } else if (tab == LibraryTab.Artists) {
                        ArtistCard(name, tracks) { select(name) }
                    } else {
                    val glyph = when (tab) {
                        LibraryTab.Artists -> StoneGlyph.Person
                        LibraryTab.Albums -> StoneGlyph.Album
                        else -> StoneGlyph.Folder
                    }
                    Row(Modifier.fillMaxWidth().clickable { select(name) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        LibraryCover(glyph = glyph, compact = compact)
                        Column(Modifier.weight(1f)) {
                            Text(name, fontSize = 16.sp)
                            Text(pluralStringResource(R.plurals.song_count, tracks.size, tracks.size), color = StonePalette.SongSubtitle, fontSize = 13.sp)
                        }
                        StoneIcon(StoneGlyph.Forward, color = StonePalette.Muted)
                    }
                    }
                }
            } else if (songLayout == VideoLibraryLayout.GRID && !compact) {
                // "Grande": two big covers per row.
                items(visible.chunked(2), key = { it.first().id }) { pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { song ->
                            Box(Modifier.weight(1f)) {
                                SongGridCard(song, current = song.id == currentId,
                                    checked = if (managing) song.id in selectedIds else null,
                                    onEdit = if (managing && selectedIds.size == 1 && song.id in selectedIds) {
                                        { tagSong = song }
                                    } else null,
                                    onLongClick = { if (!managing) { managing = true; selectedIds = setOf(song.id) } },
                                    onClick = {
                                        if (managing) selectedIds = if (song.id in selectedIds) selectedIds - song.id
                                            else selectedIds + song.id
                                        else if (canPlay) onPlay(song, visible)
                                    })
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            } else items(visible, key = { it.id }) { song ->
                // Al seleccionar, la carátula abraza el check y la fila marcada se vuelve tarjeta.
                if (managing) LibrarySongRow(song, song.id == currentId, enabled = true, compact = dense,
                    trailing = if (selectedIds.size == 1 && song.id in selectedIds) {
                        { EditTagsButton { tagSong = song } }
                    } else null, checked = song.id in selectedIds) {
                    selectedIds = if (song.id in selectedIds) selectedIds - song.id else selectedIds + song.id
                } else LibrarySongRow(song, song.id == currentId, canPlay, compact = dense,
                    onLongClick = { managing = true; selectedIds = setOf(song.id) }) { onPlay(song, visible) }
            }
        }
    }
    val selectedSongs = visible.filter { it.id in selectedIds }
    if (managing) SelectionActionBar(videos = false, enabled = selectedIds.isNotEmpty(),
        onAddTo = { pickPlaylist = true },
        onPlayNext = { selectionActions.onPlayNext(selectedSongs); managing = false; selectedIds = emptySet() },
        onShare = { runCatching { com.zirakusa.stone.nativeapp.data.library.user.SongActions.shareMany(context, selectedSongs) } },
        onDelete = { deleteConfirmVisible = true })
    }
    if (menuVisible) ModalBottomSheet(onDismissRequest = { menuVisible = false }) {
        ImmersiveWindowEffect()
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            TextButton(onClick = { menuVisible = false; managing = true }) {
                Icon(Icons.Default.CheckCircle, null); Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.manage))
            }
            TextButton(onClick = {
                menuVisible = false; selectedIds = visible.map { it.id }.toSet(); managing = true; deleteConfirmVisible = true
            }) {
                Icon(Icons.Default.Delete, null); Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.delete_album))
            }
        }
    }
    if (pickPlaylist) MultiPlaylistPicker(state.playlists, visible.filter { it.id in selectedIds },
        selectionActions.onAddToPlaylist) { pickPlaylist = false; managing = false; selectedIds = emptySet() }
    tagSong?.let { song ->
        com.zirakusa.stone.nativeapp.feature.player.sheets.TagEditorSheet(song, close = { tagSong = null },
            saved = { tagSong = null; managing = false; selectedIds = emptySet(); selectionActions.onTagsSaved() })
    }
    if (deleteConfirmVisible) AlertDialog(onDismissRequest = { deleteConfirmVisible = false },
        title = { ImmersiveWindowEffect(); Text(stringResource(R.string.delete)) },
        text = { Text(pluralStringResource(R.plurals.delete_selected_message, selectedIds.size, selectedIds.size)) },
        confirmButton = { TextButton(onClick = {
            visible.filter { it.id in selectedIds }.forEach(onDelete)
            deleteConfirmVisible = false; managing = false; selectedIds = emptySet()
        }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { deleteConfirmVisible = false }) {
            Text(stringResource(R.string.cancel))
        } })
}

/** Callbacks used by long-press selection in the library lists. */
class LibrarySelectionActions(
    val onAddToPlaylist: (String, Song) -> Unit = { _, _ -> },
    val onPlayNext: (List<Song>) -> Unit = {},
    val onTagsSaved: () -> Unit = {},
)
