package com.zirakusa.stone.nativeapp.feature.library.components

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.FieldRules
import com.zirakusa.stone.nativeapp.ui.components.StoneArtwork
import com.zirakusa.stone.nativeapp.ui.components.StoneEmptyState
import com.zirakusa.stone.nativeapp.ui.components.StoneFieldError
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the playlist screens ask of the library (create returns the new id, or null when the name is blank). */
class PlaylistActions(
    val create: (String) -> String? = { null },
    val add: (String, List<Song>) -> Unit = { _, _ -> },
    val rename: (String, String) -> Unit = { _, _ -> },
    val delete: (String) -> Unit = {},
    /** Manual order: the playlist's song ids in their new order. */
    val reorder: (String, List<String>) -> Unit = { _, _ -> },
)

/** A full-screen page over the library (back closes it). */
@Composable internal fun FullScreenPage(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        ImmersiveWindowEffect()
        Column(Modifier.fillMaxSize().background(StonePalette.Background).statusBarsPadding().navigationBarsPadding().imePadding(),
            content = content)
    }
}

@Composable private fun PageBar(title: String, onClose: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        Text(title, Modifier.weight(1f).padding(start = 8.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

/** «Nueva playlist»: cover (from the gallery) and name; Guardar creates it. */
@Composable internal fun PlaylistEditor(onClose: () -> Unit, onSave: (String, Uri?) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    // Red only after the person typed and left it empty, never on a fresh page.
    var touched by rememberSaveable { mutableStateOf(false) }
    val nameError = FieldRules.playlistName(name, touched)?.let { stringResource(R.string.state_playlist_name_required) }
    var cover by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) cover = uri.toString() }
    val context = LocalContext.current
    val preview by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, cover) {
        value = cover?.let { source -> withContext(Dispatchers.IO) { runCatching {
            context.contentResolver.openInputStream(source.toUri())?.use { input ->
                BitmapFactory.decodeStream(input, null, BitmapFactory.Options().apply { inSampleSize = 4 })
            }?.asImageBitmap() }.getOrNull() } }
    }
    FullScreenPage(onClose) {
        PageBar(stringResource(R.string.playlist_edit), onClose) {
            Button(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), cover?.toUri()) },
                modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.save)) }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 24.dp).size(150.dp).clip(RoundedCornerShape(20.dp)).background(StonePalette.Cover)
                .clickable { picker.launch("image/*") }, contentAlignment = Alignment.Center) {
                preview?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    ?: Icon(Icons.Default.Add, null, Modifier.size(40.dp), tint = StonePalette.Secondary)
            }
            FilledTonalButton(onClick = { picker.launch("image/*") }, Modifier.padding(top = 16.dp)) {
                Text(stringResource(R.string.playlist_change_image))
            }
            TextField(name, { name = it.take(200); touched = true }, Modifier.fillMaxWidth().padding(top = 36.dp), singleLine = true,
                isError = nameError != null,
                textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                placeholder = { Text(stringResource(R.string.playlist_name), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = StonePalette.Yellow, unfocusedIndicatorColor = StonePalette.Border, cursorColor = StonePalette.Yellow,
                    errorContainerColor = Color.Transparent, errorIndicatorColor = StonePalette.Danger))
            StoneFieldError(nameError, Modifier.fillMaxWidth())
            Text("${name.length} / 200", Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.End,
                color = StonePalette.Muted, fontSize = 13.sp)
        }
    }
}

/** «Agregar canciones»: pick any songs (the ones already in the list are left out) and press Agregar. */
@Composable internal fun PlaylistSongPicker(songs: List<Song>, onClose: () -> Unit, onAdd: (List<Song>) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var picked by rememberSaveable { mutableStateOf(setOf<String>()) }
    val shown = remember(songs, query) { if (query.isBlank()) songs else songs.filter { it.matches(query) } }
    FullScreenPage(onClose) {
        PageBar(stringResource(R.string.add_songs), onClose) {
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(Icons.Default.Search, stringResource(R.string.search))
            }
        }
        if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
            shape = RoundedCornerShape(28.dp), placeholder = { Text(stringResource(R.string.search)) })
        val allPicked = shown.isNotEmpty() && shown.all { it.id in picked }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            // Nothing to pick: the search found nothing, or every song is already in the playlist.
            if (shown.isEmpty()) item {
                if (query.isNotBlank()) LibraryNoResults()
                else StoneEmptyState(Icons.Default.LibraryMusic, stringResource(R.string.state_picker_empty_title),
                    stringResource(R.string.state_picker_empty_message))
            } else item {
                Row(Modifier.fillMaxWidth().clickable {
                    picked = if (allPicked) picked - shown.map { it.id }.toSet() else picked + shown.map { it.id }
                }.padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(allPicked, null, colors = RadioButtonDefaults.colors(selectedColor = StonePalette.Yellow))
                    Text(stringResource(R.string.select_all), Modifier.padding(start = 12.dp), color = StonePalette.Yellow,
                        fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            }
            items(shown, key = { it.id }) { song ->
                Row(Modifier.fillMaxWidth().clickable { picked = if (song.id in picked) picked - song.id else picked + song.id }
                    .padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(song.id in picked, null, colors = RadioButtonDefaults.colors(selectedColor = StonePalette.Yellow))
                    Box(Modifier.padding(start = 12.dp).size(52.dp).clip(RoundedCornerShape(12.dp)).background(StonePalette.Cover)) {
                        StoneArtwork(song.artworkSource, song.modifiedMs, Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(song.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(song.artist, song.album).filter { it.isNotBlank() }.joinToString(" - "),
                            color = StonePalette.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Button(enabled = picked.isNotEmpty(), onClick = { onAdd(songs.filter { it.id in picked }) },
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(56.dp), shape = CircleShape) {
            Text(stringResource(R.string.add_action), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}
