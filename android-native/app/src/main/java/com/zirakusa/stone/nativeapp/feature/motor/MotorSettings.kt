package com.zirakusa.stone.nativeapp.feature.motor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Converter
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.ui.components.SegmentBar
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** Ajustes › Convertidor: elige origen y destino; convierte música y videos a los formatos propios. Es opcional. */
@Composable fun MotorSettings(store: StoneSettingsStore?) {
    val context = LocalContext.current
    val state by Mmpt2Converter.state.collectAsState()
    var source by remember { mutableStateOf(store?.convertSource().orEmpty()) }
    var destination by remember { mutableStateOf(store?.convertDestination().orEmpty()) }
    val pickSource = treePicker { source = it; store?.setConvertSource(it) }
    val pickDestination = treePicker { destination = it; store?.setConvertDestination(it) }

    Text(stringResource(R.string.conv_hint), color = StonePalette.Muted)
    Text(stringResource(R.string.conv_optional), Modifier.padding(top = 4.dp), color = StonePalette.Text)
    Text(stringResource(R.string.conv_formats), Modifier.padding(top = 4.dp), color = StonePalette.Muted, fontSize = 13.sp)

    FolderRow(stringResource(R.string.conv_source), source, state.running) { pickSource.launch(null) }
    FolderRow(stringResource(R.string.conv_destination), destination, state.running) { pickDestination.launch(null) }

    // «Convertir sin prisa»: vale también a mitad de una pasada (desde la siguiente canción).
    var slow by remember { mutableStateOf(store?.convertSlow() ?: false) }
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.conv_slow), color = StonePalette.Text, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.conv_slow_hint), color = StonePalette.Muted, fontSize = 13.sp)
        }
        Switch(slow, { slow = it; store?.setConvertSlow(it); Mmpt2Converter.slow = it })
    }

    if (state.running) {
        OutlinedButton(onClick = { Mmpt2Converter.stop() }, Modifier.fillMaxWidth().padding(top = 18.dp)) {
            Text(stringResource(R.string.conv_stop))
        }
    } else {
        Button(
            onClick = {
                Mmpt2Converter.start(context, source.toUri(), destination.toUri(), slow = slow)
            },
            Modifier.fillMaxWidth().padding(top = 18.dp),
            enabled = source.isNotEmpty() && destination.isNotEmpty() && source != destination,
        ) { Text(stringResource(R.string.conv_start)) }
        if (source.isNotEmpty() && source == destination)
            Text(stringResource(R.string.conv_same_folder), Modifier.padding(top = 8.dp), color = StonePalette.Muted, fontSize = 13.sp)
    }

    // Una línea de carga: «Convirtiendo 3 de 12: canción.mp3», y al terminar, el resumen.
    if (state.running) {
        SegmentBar(if (state.total > 0) state.fraction else null, Modifier.padding(top = 14.dp))
        Text(stringResource(R.string.conv_progress, state.index, state.total, state.current),
            Modifier.padding(top = 6.dp), color = StonePalette.Text, fontSize = 14.sp)
    } else if (state.message.isNotEmpty()) {
        Text(state.message, Modifier.padding(top = 14.dp), color = StonePalette.Yellow, fontSize = 14.sp)
    }
}

@Composable private fun FolderRow(title: String, folder: String, locked: Boolean, onPick: () -> Unit) {
    Text(title, Modifier.padding(top = 18.dp), color = StonePalette.Yellow, fontWeight = FontWeight.Bold)
    Text(if (folder.isEmpty()) stringResource(R.string.conv_no_folder) else folderLabel(folder),
        Modifier.padding(top = 4.dp), color = StonePalette.Text, fontSize = 17.sp)
    OutlinedButton(onClick = onPick, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !locked) {
        Text(stringResource(if (folder.isEmpty()) R.string.conv_pick else R.string.conv_change))
    }
}

/** Selector de carpeta (SAF) que guarda el permiso de lectura y escritura para siempre. */
@Composable private fun treePicker(onPicked: (String) -> Unit): ActivityResultLauncher<Uri?> {
    val context: Context = LocalContext.current
    return rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        onPicked(uri.toString())
    }
}

/** El nombre que la persona reconoce: «Music/Stone» en vez del `content://` completo. */
internal fun folderLabel(folder: String): String = runCatching {
    DocumentsContract.getTreeDocumentId(folder.toUri()).substringAfter(':').ifEmpty { "/" }
}.getOrDefault(folder)
