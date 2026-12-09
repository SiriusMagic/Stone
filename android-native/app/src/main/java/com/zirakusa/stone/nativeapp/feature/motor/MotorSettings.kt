package com.zirakusa.stone.nativeapp.feature.motor

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionService
import com.zirakusa.stone.nativeapp.data.library.convert.LibraryConverter
import com.zirakusa.stone.nativeapp.data.library.convert.MotorSongs
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import kotlinx.coroutines.launch
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** Ajustes › Carpeta de destino: dónde vive la biblioteca convertida, su calidad y el estado de la conversión. */
@Composable fun MotorSettings(store: StoneSettingsStore?, audioDurationMs: Long) {
    val context = LocalContext.current
    var folder by remember { mutableStateOf(store?.motorFolder().orEmpty()) }
    var quality by remember { mutableIntStateOf(store?.motorQuality() ?: 0) }
    val state by LibraryConverter.state.collectAsState()
    val picker = rememberMotorFolderPicker(context, store) {
        folder = it
        store?.setMotorSignature("")
        ConversionService.start(context)
    }
    Text(stringResource(R.string.motor_settings_hint), color = StonePalette.Muted)
    Text(stringResource(R.string.motor_folder), Modifier.padding(top = 18.dp), color = StonePalette.Yellow,
        fontWeight = FontWeight.Bold)
    Text(if (folder.isEmpty()) stringResource(R.string.motor_no_folder) else folderLabel(folder),
        Modifier.padding(top = 4.dp), color = StonePalette.Text, fontSize = 17.sp)
    OutlinedButton(onClick = { picker.launch(null) }, Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(if (folder.isEmpty()) R.string.motor_pick_folder else R.string.motor_change_folder))
    }
    Text(stringResource(R.string.motor_quality), Modifier.padding(top = 18.dp), color = StonePalette.Yellow,
        fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.motor_quality_change_hint), color = StonePalette.Muted, fontSize = 13.sp)
    QualityChoice(quality, audioDurationMs, { quality = it; store?.setMotorQuality(it); ConversionService.start(context) }, Modifier.padding(top = 8.dp))
    // Siempre a la vista: si avanza de verdad, si está en pausa o si falló, y por qué.
    MotorStatusCard(state, rememberMotorKind(state), Modifier.padding(top = 18.dp),
        onPause = { ConversionService.pause(context) }, onRetry = { ConversionService.start(context) })
    if (!state.running && folder.isNotEmpty()) {
        if (state.converted > 0) Text(stringResource(R.string.motor_done_summary, state.converted, state.failed),
            Modifier.padding(top = 18.dp), color = StonePalette.Muted)
        Button(onClick = { ConversionService.start(context) }, Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(stringResource(R.string.motor_convert_pending))
        }
    }
    if (folder.isNotEmpty()) LoadFromFolder()
    MotorProblems(state, Modifier.padding(top = 18.dp))
}

/** «Cargar música de la carpeta»: lo ya convertido entra en la biblioteca y suena con el motor. */
@Composable private fun LoadFromFolder() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<MotorSongs.Result?>(null) }
    OutlinedButton(onClick = {
        loading = true
        scope.launch {
            val known = runCatching { LibraryRepository(context).cached().songs.map { it.uri } }.getOrDefault(emptyList())
            result = MotorSongs(context).load(known)
            loading = false
        }
    }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = !loading) {
        Text(stringResource(if (loading) R.string.motor_loading_music else R.string.motor_load_music))
    }
    Text(stringResource(R.string.motor_load_hint), Modifier.padding(top = 4.dp), color = StonePalette.Muted, fontSize = 13.sp)
    result?.let { r ->
        val text = when (r.error) {
            "" -> pluralStringResource(R.plurals.motor_loaded, r.songs, r.songs, r.alreadyInLibrary)
            "empty" -> stringResource(R.string.motor_load_empty)
            else -> stringResource(R.string.motor_error_reason, r.error)
        }
        Text(text, Modifier.padding(top = 8.dp), color = if (r.error.isEmpty()) StonePalette.Yellow else StonePalette.Muted)
    }
}
