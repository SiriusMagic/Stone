package com.zirakusa.stone.nativeapp.feature.together

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.library.components.LibrarySearch
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** La música de este teléfono, para poner una canción en la cola de todos. Los videos no entran. */
@Composable internal fun TogetherSongPicker(songs: List<Song>, onPick: (Song) -> Unit, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(songs, query) { songs.filter { !it.isVideo && (query.isBlank() || it.matches(query)) } }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.together_add), Modifier.padding(start = 24.dp, bottom = 10.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        LibrarySearch(query) { query = it }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(shown, key = { it.id }) { song ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(song) }.padding(horizontal = 24.dp, vertical = 10.dp)) {
                    Text(song.title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = StonePalette.SongSubtitle, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
