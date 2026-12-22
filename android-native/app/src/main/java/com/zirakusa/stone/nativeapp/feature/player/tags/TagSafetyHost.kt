package com.zirakusa.stone.nativeapp.feature.player.tags

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTagEditor
import com.zirakusa.stone.nativeapp.data.library.tags.MediaFileIo
import com.zirakusa.stone.nativeapp.data.library.tags.SafeFileReplace
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The same, without a screen: the first thing that starts in Stone's process (Arka's channel, created before the
 * player or the screen) clears the leftovers at once and finishes interrupted saves in the background. What needs
 * the person's permission waits, untouched, for [TagSafetyHost].
 */
object TagSafety {
    fun atProcessStart(context: android.content.Context) {
        val app = context.applicationContext
        AudioTagEditor.clearLeftovers(app)
        Thread({ runCatching { MediaFileIo.recoverPending(app) } }, "stone-tag-safety").start()
    }
}

/**
 * When the screen starts: clears copies a tag edit left in the cache (once per process; usually already done by
 * [TagSafety.atProcessStart]) and finishes any save the app could not finish (it died while writing). It runs again
 * when the screen is recreated; [SafeFileReplace]'s lock makes it wait for a save in progress, and a marker gone by
 * then is left alone. The file goes back to how it was; if Android took the write access away, the person is asked
 * for it again. A backup is never deleted until its file is good, so «Más tarde» just asks again next time.
 */
@Composable fun TagSafetyHost() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var needsAccess by remember { mutableStateOf<SafeFileReplace.Pending?>(null) }
    val restored = stringResource(R.string.tags_recovered)
    suspend fun recoverAll() {
        val (fixed, blocked) = withContext(Dispatchers.IO) { MediaFileIo.recoverPending(context) }
        if (fixed > 0) Toast.makeText(context, restored, Toast.LENGTH_LONG).show()
        needsAccess = blocked.firstOrNull()
    }
    val grant = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) scope.launch { recoverAll() }
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { AudioTagEditor.clearLeftovers(context) }
        recoverAll()
    }
    needsAccess?.let { entry ->
        AlertDialog(onDismissRequest = { needsAccess = null },
            title = { ImmersiveWindowEffect(); Text(stringResource(R.string.tags_recover_title)) },
            text = { Text(stringResource(R.string.tags_recover_message)) },
            confirmButton = { TextButton(onClick = {
                needsAccess = null
                // Only MediaStore files have Android's dialog; a chosen folder is granted again in Ajustes.
                if (entry.key.toUri().authority == android.provider.MediaStore.AUTHORITY)
                    runCatching { MediaFileIo.writeConsentRequest(context, listOf(entry.key)) }.getOrNull()?.let {
                        grant.launch(IntentSenderRequest.Builder(it).build())
                    }
            }) { Text(stringResource(R.string.tags_recover_allow)) } },
            dismissButton = { TextButton(onClick = { needsAccess = null }) { Text(stringResource(R.string.tags_recover_later)) } })
    }
}
