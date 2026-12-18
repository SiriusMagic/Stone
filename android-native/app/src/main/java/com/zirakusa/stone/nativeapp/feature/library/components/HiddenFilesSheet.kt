package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Ajustes › Archivos ocultos: voice and call recordings Stone hid on its own, plus songs hidden with
 * «Ocultar». The files stay on the device; «Mostrar» brings one back to the library.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun HiddenFilesSheet(songs: List<Song>, show: (Song) -> Unit, dismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = StonePalette.Chip,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ImmersiveWindowEffect()
        Column(Modifier.fillMaxHeight(.8f).padding(horizontal = 20.dp)) {
            Text("${stringResource(R.string.hidden_files)} (${songs.size})",
                style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.hidden_files_hint), color = StonePalette.Muted,
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            if (songs.isEmpty()) Text(stringResource(R.string.hidden_files_empty),
                Modifier.padding(top = 32.dp), color = StonePalette.Muted)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(songs, key = { it.id }) { song -> HiddenRow(song) { show(song) } }
            }
        }
    }
}

@Composable private fun HiddenRow(song: Song, show: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(StonePalette.Surface)
        .border(1.dp, StonePalette.Border, shape).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(if (song.recording) Icons.Outlined.Mic else Icons.Outlined.VisibilityOff, null,
            Modifier.padding(end = 12.dp).size(20.dp), tint = StonePalette.Muted)
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trashDetails(song, LocalContext.current), color = StonePalette.Muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        Surface(onClick = show, shape = CircleShape, color = StonePalette.Yellow.copy(alpha = .14f)) {
            Text(stringResource(R.string.show_hidden), Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                color = StonePalette.Yellow, fontWeight = FontWeight.SemiBold)
        }
    }
}
