package com.zirakusa.stone.nativeapp.feature.player.tags

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTagEditor
import com.zirakusa.stone.nativeapp.data.library.tags.MediaFileIo
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect

/**
 * Runs a write action on a media file, first asking Android for write consent when the file
 * comes from the device-wide MediaStore index (Android 11+). Folder files need no dialog from Android; with
 * [confirmForeign], Stone itself asks before changing one that is not a `.mmpt2` (the person's original).
 */
@Composable internal fun rememberMediaWriteGate(confirmForeign: Boolean = false): (uri: String, action: () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) pending?.invoke()
        pending = null
    }
    var question by remember { mutableStateOf<(() -> Unit)?>(null) }
    question?.let { action ->
        AlertDialog(onDismissRequest = { question = null },
            title = { ImmersiveWindowEffect(); Text(stringResource(R.string.tags_confirm_title)) },
            text = { Text(stringResource(R.string.tags_confirm_message)) },
            confirmButton = { TextButton(onClick = { question = null; action() }) { Text(stringResource(R.string.tags_change)) } },
            dismissButton = { TextButton(onClick = { question = null }) { Text(stringResource(R.string.cancel)) } })
    }
    return { uri, action ->
        val sender = if (MediaFileIo.needsWriteConsent(context, uri))
            MediaFileIo.writeConsentRequest(context, listOf(uri)) else null
        if (sender == null && confirmForeign && !AudioTagEditor(context).isOwn(uri)) question = action
        else if (sender == null) action() else {
            pending = action
            launcher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }
}
