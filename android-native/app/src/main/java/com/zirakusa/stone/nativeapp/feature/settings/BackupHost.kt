package com.zirakusa.stone.nativeapp.feature.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsIndex
import com.zirakusa.stone.nativeapp.data.library.user.UserDataMerge
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.zirakusa.stone.nativeapp.BuildConfig
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.feature.player.findActivity
import com.zirakusa.stone.nativeapp.data.library.scan.DeviceMediaAccess
import com.zirakusa.stone.nativeapp.data.persistence.SafeDocumentWrite
import com.zirakusa.stone.nativeapp.data.persistence.StoneBackup
import com.zirakusa.stone.nativeapp.playback.control.PlaybackViewModel
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Who asked for a copy: the buttons in Ajustes › Copia de seguridad or an agent (`backup_export`, `backup_restore`, `backup_import_lite`). */
object BackupRequests {
    enum class Kind { Export, Restore, ImportLite }
    var pending by mutableStateOf<Kind?>(null)
    /** False when no screen is there to show Android's file dialog. */
    @Volatile var hostReady = false
    fun ask(kind: Kind): Boolean { if (!hostReady) return false; pending = kind; return true }
}

/**
 * Always on screen (in StoneApp): Android's «save as» and «open» dialogs for the copy, and the question before a restore.
 * «Traer de Stone Lite» uses the same file dialog, but adds to what Stone has instead of replacing it.
 * Nothing is replaced until the person taps «Restaurar»; afterwards the library and the equalizer reload and the
 * screen restarts so the theme and language apply.
 */
@Composable fun BackupHost(playback: PlaybackViewModel?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var toRestore by remember { mutableStateOf<StoneBackup.Copy?>(null) }
    var toMerge by remember { mutableStateOf<Pair<StoneBackup.Copy, UserDataMerge.Report>?>(null) }
    var merging by remember { mutableStateOf(false) }
    val saved = stringResource(R.string.backup_saved)
    val saveFailed = stringResource(R.string.backup_save_failed)
    val failedKept = stringResource(R.string.backup_save_failed_kept)
    val failedLost = stringResource(R.string.backup_save_failed_lost)
    val failedUnknown = stringResource(R.string.backup_save_failed_unknown)
    val nothingNew = stringResource(R.string.lite_import_nothing)
    val brought = stringResource(R.string.backup_restored)
    val tooLarge = stringResource(R.string.backup_target_too_large)
    val invalid = stringResource(R.string.backup_invalid)
    val restored = stringResource(R.string.backup_restored)
    DisposableEffect(Unit) { BackupRequests.hostReady = true; onDispose { BackupRequests.hostReady = false } }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            // The whole copy is built and checked in memory first; only a finished copy is written to the chosen file.
            // What that file held (an older copy) is kept aside and written back if the new one fails.
            val outcome = withContext(Dispatchers.IO) {
                val bytes = runCatching { StoneBackup(context).exportChecked(BuildConfig.VERSION_NAME) }.getOrNull()
                    ?: return@withContext null
                SafeDocumentWrite.write(bytes, context.cacheDir,
                    read = { context.contentResolver.openInputStream(uri) },
                    write = { context.contentResolver.openOutputStream(uri, "wt") ?: error("no output") })
            }
            val message = when (outcome) {
                SafeDocumentWrite.Outcome.WRITTEN -> saved
                SafeDocumentWrite.Outcome.FAILED_OLD_KEPT -> failedKept
                SafeDocumentWrite.Outcome.FAILED_OLD_LOST -> failedLost
                SafeDocumentWrite.Outcome.FAILED_OLD_UNKNOWN -> failedUnknown
                SafeDocumentWrite.Outcome.TOO_LARGE -> tooLarge
                // Nothing written (the copy could not be built) or the chosen file was empty: nothing was lost.
                SafeDocumentWrite.Outcome.FAILED_WAS_EMPTY, null -> saveFailed
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val copy = withContext(Dispatchers.IO) { runCatching {
                val text = context.contentResolver.openInputStream(uri)!!.use { input ->
                    input.readBytes().also { if (it.size > StoneBackup.MAX_CHARS) error("too large") }.decodeToString()
                }
                StoneBackup(context).parse(text)
            }.getOrNull() }
            when {
                copy == null -> Toast.makeText(context, invalid, Toast.LENGTH_LONG).show()
                !merging -> toRestore = copy
                else -> {
                    val report = withContext(Dispatchers.IO) { StoneBackup(context).preview(copy).report }
                    if (report.total == 0) Toast.makeText(context, nothingNew, Toast.LENGTH_LONG).show()
                    else toMerge = copy to report
                }
            }
        }
    }
    val request = BackupRequests.pending
    LaunchedEffect(request) {
        when (request) {
            BackupRequests.Kind.Export -> runCatching { create.launch("stone-copia-${java.time.LocalDate.now()}.json") }
            BackupRequests.Kind.Restore, BackupRequests.Kind.ImportLite -> runCatching {
                merging = request == BackupRequests.Kind.ImportLite
                open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
            null -> Unit
        }
        BackupRequests.pending = null
    }
    toMerge?.let { (copy, r) ->
        AlertDialog(onDismissRequest = { toMerge = null },
            title = { ImmersiveWindowEffect(); Text(stringResource(R.string.lite_import)) },
            text = { Text(stringResource(R.string.lite_import_confirm, r.playlists, r.favorites, r.counters, r.hidden, r.lyrics)) },
            confirmButton = { TextButton(onClick = {
                toMerge = null
                scope.launch {
                    withContext(Dispatchers.IO) { StoneBackup(context).merge(copy) }
                    LyricsIndex.reload(context)
                    DeviceMediaAccess.reloadRequests.tryEmit(Unit)
                    Toast.makeText(context, brought, Toast.LENGTH_SHORT).show()
                }
            }) { Text(stringResource(R.string.add_action)) } },
            dismissButton = { TextButton(onClick = { toMerge = null }) { Text(stringResource(R.string.cancel)) } })
    }
    toRestore?.let { copy ->
        val s = copy.summary
        AlertDialog(onDismissRequest = { toRestore = null },
            title = { ImmersiveWindowEffect(); Text(stringResource(R.string.backup_confirm_title)) },
            text = { Text(stringResource(R.string.backup_confirm_message, s.playlists, s.favorites, s.plays, s.lyrics, s.settings)) },
            confirmButton = { TextButton(onClick = {
                toRestore = null
                scope.launch {
                    withContext(Dispatchers.IO) { StoneBackup(context).restore(copy) }
                    DeviceMediaAccess.reloadRequests.tryEmit(Unit)
                    playback?.reloadSaved()
                    Toast.makeText(context, restored, Toast.LENGTH_SHORT).show()
                    context.findActivity()?.recreate()
                }
            }) { Text(stringResource(R.string.backup_restore_action)) } },
            dismissButton = { TextButton(onClick = { toRestore = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

/** Ajustes › Copia de seguridad. */
@Composable internal fun BackupSettings() {
    Text(stringResource(R.string.backup_hint), color = StonePalette.Muted)
    SettingsGroup {
        Button(onClick = { BackupRequests.ask(BackupRequests.Kind.Export) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.backup_export)) }
        OutlinedButton(onClick = { BackupRequests.ask(BackupRequests.Kind.Restore) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.backup_restore)) }
    }
    SettingsGroup {
        Text(stringResource(R.string.lite_import_hint), color = StonePalette.Muted)
        OutlinedButton(onClick = { BackupRequests.ask(BackupRequests.Kind.ImportLite) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.lite_import)) }
    }
}
