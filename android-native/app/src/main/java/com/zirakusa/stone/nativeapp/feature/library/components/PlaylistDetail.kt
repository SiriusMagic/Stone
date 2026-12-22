package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import com.zirakusa.stone.core.PlaylistMoves
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.FieldRules
import com.zirakusa.stone.nativeapp.ui.components.StoneArtwork
import com.zirakusa.stone.nativeapp.ui.components.StoneFieldError
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import java.text.Collator

/** How the songs of one playlist are listed (the order they were added in is the default). */
enum class PlaylistOrder(val label: Int) {
    Added(R.string.sort_added), Title(R.string.sort_title), Artist(R.string.artists), Album(R.string.albums),
    Duration(R.string.sort_duration);

    fun apply(songs: List<Song>): List<Song> {
        val collator = Collator.getInstance()
        return when (this) {
            Added -> songs
            Title -> songs.sortedWith { a, b -> collator.compare(a.title, b.title) }
            Artist -> songs.sortedWith { a, b -> collator.compare(a.artist, b.artist) }
            Album -> songs.sortedWith { a, b -> collator.compare(a.album, b.album) }
            Duration -> songs.sortedBy { it.durationMs }
        }
    }
}

/**
 * One of the user's playlists: back, sort and ⋮ on top; the cover (tap to pick one from the gallery); the name
 * (pencil renames); Reproducir / Aleatorio; the songs; «Agregar canciones». «Administrar» turns the rows into a
 * selection to remove several at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun LazyListScope.playlistDetail(id: String, name: String, tracks: List<Song>, coverUri: String?, currentId: String,
    canPlay: Boolean, compact: Boolean, onBack: () -> Unit, onPlay: (Song, List<Song>) -> Unit, onPickCover: () -> Unit,
    onAddSongs: () -> Unit, onRename: (String) -> Unit, onDelete: () -> Unit, onRemove: (Song) -> Unit,
    order: PlaylistOrder, onOrder: (PlaylistOrder) -> Unit, managing: Boolean, picked: Set<String>,
    onManaging: (Boolean) -> Unit, onPicked: (Set<String>) -> Unit, onReorder: (List<String>) -> Unit = {}) {
    val shown = order.apply(tracks)
    item(key = "top") { DetailBar(onBack, order, onOrder, onAddSongs, { onManaging(true); onPicked(emptySet()) }, onDelete) }
    item(key = "cover") {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(200.dp).clip(RoundedCornerShape(28.dp)).background(StonePalette.Cover).clickable(onClick = onPickCover),
                contentAlignment = Alignment.Center) {
                val first = tracks.firstOrNull()
                when {
                    !coverUri.isNullOrBlank() -> StoneArtwork(coverUri, 0L, Modifier.fillMaxSize())
                    first != null -> StoneArtwork(first.artworkSource, first.modifiedMs, Modifier.fillMaxSize())
                    else -> Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(72.dp), tint = StonePalette.Secondary)
                }
            }
        }
    }
    item(key = "name") { NameRow(name, tracks.size, onRename) }
    if (tracks.isNotEmpty() && !managing) item(key = "play") {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(enabled = canPlay, onClick = { onPlay(shown.first(), shown) }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Default.PlayArrow, null, tint = StonePalette.Yellow); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.play), color = StonePalette.Yellow, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            FilledTonalButton(enabled = canPlay, onClick = { val mix = shown.shuffled(); onPlay(mix.first(), mix) },
                modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(Icons.Default.Shuffle, null, tint = StonePalette.Yellow); Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.shuffle), color = StonePalette.Yellow, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        }
    }
    if (managing) item(key = "manage") {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onManaging(false); onPicked(emptySet()) }) { Text(stringResource(R.string.cancel)) }
            Spacer(Modifier.weight(1f))
            Button(enabled = picked.isNotEmpty(), onClick = {
                shown.filter { it.id in picked }.forEach(onRemove); onManaging(false); onPicked(emptySet())
            }) { Text(stringResource(R.string.playlist_remove_selected, picked.size)) }
        }
    }
    // «Orden de agregado» is the playlist's own order: there each row has a handle to drag it up or down.
    val draggable = order == PlaylistOrder.Added && !managing && shown.size > 1
    items(shown, key = { it.id }) { song ->
        val latest by rememberUpdatedState(shown)
        var dragging by remember { mutableStateOf(false) }
        var offset by remember { mutableFloatStateOf(0f) }
        var rowHeight by remember { mutableIntStateOf(0) }
        Row(Modifier.fillMaxWidth().onSizeChanged { rowHeight = it.height }.zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { if (dragging) { translationY = offset; shadowElevation = 8.dp.toPx() } },
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                LibrarySongRow(song, song.id == currentId, canPlay, compact = compact, checked = if (managing) song.id in picked else null) {
                    if (managing) onPicked(if (song.id in picked) picked - song.id else picked + song.id) else onPlay(song, shown)
                }
            }
            if (draggable) Icon(Icons.Default.DragHandle, stringResource(R.string.hold_to_reorder),
                Modifier.size(40.dp).pointerInput(song.id) {
                    fun step(by: Int) {
                        val ids = latest.map { it.id }
                        val from = ids.indexOf(song.id)
                        if (from + by in ids.indices) onReorder(PlaylistMoves.move(ids, from, from + by))
                    }
                    detectDragGestures(onDragStart = { dragging = true; offset = 0f },
                        onDragEnd = { dragging = false; offset = 0f }, onDragCancel = { dragging = false; offset = 0f }) { change, amount ->
                        change.consume()
                        offset += amount.y
                        val stepPx = rowHeight.coerceAtLeast(1).toFloat()
                        while (offset >= stepPx && latest.lastOrNull()?.id != song.id) { step(1); offset -= stepPx }
                        while (offset <= -stepPx && latest.firstOrNull()?.id != song.id) { step(-1); offset += stepPx }
                    }
                }, tint = StonePalette.Muted)
        }
    }
    if (!managing) item(key = "add") {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onAddSongs).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(StonePalette.Surface), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, null, tint = StonePalette.Secondary)
            }
            Text(stringResource(R.string.add_songs), Modifier.padding(start = 16.dp), color = StonePalette.Secondary,
                fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DetailBar(onBack: () -> Unit, order: PlaylistOrder, onOrder: (PlaylistOrder) -> Unit,
    onAddSongs: () -> Unit, onManage: () -> Unit, onDelete: () -> Unit) {
    var sortMenu by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = CircleShape, color = StonePalette.Surface) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        }
        Spacer(Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(28.dp), color = StonePalette.Surface) {
            Row {
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, stringResource(R.string.sort)) }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        PlaylistOrder.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(stringResource(option.label), color = if (option == order) StonePalette.Yellow else StonePalette.Text) },
                                onClick = { onOrder(option); sortMenu = false })
                        }
                    }
                }
                IconButton(onClick = { sheet = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more_options)) }
            }
        }
    }
    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = StonePalette.Surface) {
        ImmersiveWindowEffect()
        MenuRow(Icons.Default.AddCircleOutline, R.string.add_songs) { sheet = false; onAddSongs() }
        MenuRow(Icons.Default.TaskAlt, R.string.manage) { sheet = false; onManage() }
        MenuRow(Icons.Default.DeleteOutline, R.string.delete_playlist) { sheet = false; confirmDelete = true }
        Spacer(Modifier.height(24.dp))
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { ImmersiveWindowEffect(); Text(stringResource(R.string.delete_playlist)) },
        text = { Text(stringResource(R.string.delete_playlist_message)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.delete), color = StonePalette.Danger) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(28.dp), tint = StonePalette.Secondary)
        Text(stringResource(label), Modifier.padding(start = 20.dp), fontSize = 19.sp)
    }
}

@Composable private fun NameRow(name: String, count: Int, onRename: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var draft by rememberSaveable { mutableStateOf(name) }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.clickable { draft = name; editing = true }, verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontSize = 26.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Default.Edit, stringResource(R.string.rename), Modifier.padding(start = 8.dp).size(22.dp), tint = StonePalette.Secondary)
        }
        Text(pluralStringResource(R.plurals.song_count, count, count), color = StonePalette.Muted, modifier = Modifier.padding(top = 6.dp))
    }
    if (editing) AlertDialog(onDismissRequest = { editing = false },
        title = { ImmersiveWindowEffect(); Text(stringResource(R.string.rename)) },
        text = {
            // The name starts filled in, so an empty one is always the person's doing: say it under the field.
            val nameError = FieldRules.playlistName(draft)?.let { stringResource(R.string.state_playlist_name_required) }
            Column {
                OutlinedTextField(draft, { draft = it.take(200) }, singleLine = true, isError = nameError != null,
                    label = { Text(stringResource(R.string.playlist_name)) })
                StoneFieldError(nameError)
            }
        },
        confirmButton = { TextButton(enabled = draft.isNotBlank(), onClick = { onRename(draft.trim()); editing = false }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = { editing = false }) { Text(stringResource(R.string.cancel)) } })
}
