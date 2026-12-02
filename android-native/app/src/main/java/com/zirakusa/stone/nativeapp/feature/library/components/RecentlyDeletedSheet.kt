package com.zirakusa.stone.nativeapp.feature.library.components

import android.app.Activity
import androidx.core.net.toUri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Trash: restore a song or remove its file from the device after confirmation. A song leaves the
 * list only once its file is really gone; while that runs its row shows progress and cannot be
 * deleted again, and a confirmation whose songs already left the list closes by itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun RecentlyDeletedSheet(songs: List<Song>, restore: (Song) -> Unit,
    deletePermanently: (List<Song>, (List<Song>) -> Unit) -> Unit, dismiss: () -> Unit,
    markPurged: (List<Song>) -> Unit = {}) {
    val context = LocalContext.current
    val stoneResources = androidx.compose.ui.platform.LocalResources.current
    // Songs whose deletion was confirmed and has not finished yet (Stone's or Android's own dialog).
    var busyIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    fun warnFailed(count: Int) {
        if (count > 0) Toast.makeText(context, stoneResources.getQuantityString(
            R.plurals.delete_forever_failed, count, count), Toast.LENGTH_LONG).show()
    }
    // Android 11+ only lets the user (not the app) delete media found through MediaStore.
    var systemPending by remember { mutableStateOf<List<Song>>(emptyList()) }
    val systemDelete = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        // Refused or cancelled: the files are still there, so they stay in the trash with a warning.
        if (result.resultCode == Activity.RESULT_OK) markPurged(systemPending) else warnFailed(systemPending.size)
        busyIds = busyIds - systemPending.mapTo(HashSet()) { it.id }
        systemPending = emptyList()
    }
    var pending by remember { mutableStateOf<List<Song>?>(null) }
    // The list changed under an open confirmation: keep only songs still waiting in the trash.
    LaunchedEffect(songs) {
        val ids = songs.mapTo(HashSet()) { it.id }
        busyIds = busyIds intersect ids
        pending = pending?.filter { it.id in ids }?.takeIf { it.isNotEmpty() }
    }
    val idle = songs.filterNot { it.id in busyIds }
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = StonePalette.Chip,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ImmersiveWindowEffect()
        Column(Modifier.fillMaxHeight(.8f).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(stringResource(R.string.recently_deleted), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.recently_deleted_hint), color = StonePalette.Muted,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (songs.isNotEmpty()) EmptyTrashPill(enabled = idle.isNotEmpty()) { pending = idle }
            }
            Spacer(Modifier.height(16.dp))
            if (songs.isEmpty()) Text(stringResource(R.string.trash_empty),
                Modifier.padding(top = 32.dp), color = StonePalette.Muted)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(songs, key = { it.id }) { song ->
                    TrashRow(song, busy = song.id in busyIds, { restore(song) }, { pending = listOf(song) })
                }
            }
        }
    }
    pending?.let { targets ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.delete_forever_title)) },
            text = { Text(pluralStringResource(R.plurals.delete_forever_message, targets.size, targets.size)) },
            // Irreversible: the red button carries the weight, "Cancelar" stays neutral.
            confirmButton = { Button(onClick = {
                pending = null
                busyIds = busyIds + targets.map { it.id }
                deletePermanently(targets) { failed ->
                    val media = if (Build.VERSION.SDK_INT >= 30)
                        failed.filter { it.uri.startsWith("content://media/") } else emptyList()
                    val launched = media.isNotEmpty() && Build.VERSION.SDK_INT >= 30 && runCatching {
                        val request = MediaStore.createDeleteRequest(context.contentResolver, media.map { it.uri.toUri() })
                        systemPending = media
                        systemDelete.launch(IntentSenderRequest.Builder(request.intentSender).build())
                    }.isSuccess
                    val waiting = if (launched) media.mapTo(HashSet()) { it.id } else emptySet()
                    busyIds = busyIds - failed.map { it.id }.filterNot { it in waiting }.toSet()
                    warnFailed(failed.size - waiting.size)
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = StonePalette.DangerStrong,
                contentColor = Color.White)) {
                Text(stringResource(R.string.delete_forever), fontWeight = FontWeight.Bold)
            } },
            dismissButton = { TextButton(onClick = { pending = null },
                colors = ButtonDefaults.textButtonColors(contentColor = StonePalette.Secondary)) {
                Text(stringResource(R.string.cancel))
            } })
    }
}

/** "Vaciar": a soft red pill, clearly destructive without shouting. */
@Composable private fun EmptyTrashPill(enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = CircleShape,
        color = StonePalette.Danger.copy(alpha = if (enabled) .14f else .06f)) {
        Text(stringResource(R.string.empty_trash), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = StonePalette.Danger.copy(alpha = if (enabled) 1f else .4f), fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun TrashRow(song: Song, busy: Boolean, restore: () -> Unit, deleteForever: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(StonePalette.Surface)
        .border(1.dp, StonePalette.Border, shape).padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trashDetails(song, LocalContext.current), color = StonePalette.Muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        if (busy) CircularProgressIndicator(Modifier.padding(end = 10.dp).size(24.dp).testTag("trash-busy"),
            color = StonePalette.Danger, strokeWidth = 2.dp)
        else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrashAction(Icons.Outlined.Restore, stringResource(R.string.restore), StonePalette.Yellow, restore)
            TrashAction(Icons.Outlined.DeleteForever, stringResource(R.string.delete_forever), StonePalette.Danger, deleteForever)
        }
    }
}

/** Round, tinted button with a long-press tooltip naming the action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun TrashAction(icon: ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    TooltipBox(TooltipDefaults.rememberPlainTooltipPositionProvider(), { PlainTooltip { Text(label) } },
        rememberTooltipState()) {
        IconButton(onClick = onClick, modifier = Modifier.size(42.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = tint.copy(alpha = .14f))) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}

/** "Artista · 3:12 · 4,5 MB": enough to recognise a file before deleting it for good. */
internal fun trashDetails(song: Song, context: android.content.Context): String = listOfNotNull(
    song.artist.takeIf { it.isNotBlank() },
    song.durationMs.takeIf { it > 0 }?.let { ms -> "%d:%02d".format(java.util.Locale.ROOT, ms / 60_000, ms / 1000 % 60) },
    song.size.takeIf { it > 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) },
).joinToString(" · ")
