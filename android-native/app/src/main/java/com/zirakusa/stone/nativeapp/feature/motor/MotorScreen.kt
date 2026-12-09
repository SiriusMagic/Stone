package com.zirakusa.stone.nativeapp.feature.motor

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.MotorSpace
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionState
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Paso obligatorio del motor, dibujado sobre la app como la bienvenida:
 * 1. Elegir la carpeta de destino y la calidad (con lo que ocupará).
 * 2. La pantalla de carga mientras se indexa y convierte; «Seguir usando Stone» la oculta y la conversión sigue
 *    en segundo plano (notificación y Ajustes › Carpeta de destino).
 * 3. «¡Listo!» con el resumen.
 */
@Composable fun MotorScreen(folder: String, quality: Int, audioDurationMs: Long, state: ConversionState,
    onPickFolder: () -> Unit, onQuality: (Int) -> Unit, onStart: () -> Unit, onHide: () -> Unit) {
    Column(Modifier.fillMaxSize().background(StonePalette.Background)
        .background(Brush.verticalGradient(listOf(StonePalette.Yellow.copy(alpha = .16f), StonePalette.Background)))
        .clickable(remember { MutableInteractionSource() }, indication = null) {}
        .systemBarsPadding().padding(horizontal = 24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            state.running -> {
                Title(R.string.motor_loading_title)
                MotorLoading(state)
                Spacer(Modifier.weight(1f, fill = false))
                OutlinedButton(onClick = onHide, Modifier.fillMaxWidth().padding(vertical = 20.dp).height(54.dp),
                    shape = RoundedCornerShape(30.dp)) { Text(stringResource(R.string.motor_keep_using)) }
            }
            state.phase == ConversionState.Phase.FINISHED || state.phase == ConversionState.Phase.FAILED ||
                state.phase == ConversionState.Phase.PAUSED -> {
                Title(if (state.phase == ConversionState.Phase.FINISHED && !state.empty) R.string.motor_done_title else R.string.motor_failed_title)
                Text(stringResource(R.string.motor_done_summary, state.converted, state.failed), Modifier.padding(top = 12.dp),
                    color = StonePalette.Muted, fontSize = 16.sp, textAlign = TextAlign.Center)
                val context = androidx.compose.ui.platform.LocalContext.current
                MotorStatusCard(state, rememberMotorKind(state), Modifier.padding(top = 16.dp),
                    onPause = { com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.pause(context) },
                    onRetry = { com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.start(context) })
                MotorProblems(state, Modifier.padding(top = 16.dp))
                Button(onClick = onHide, Modifier.fillMaxWidth().padding(vertical = 24.dp).height(58.dp),
                    shape = RoundedCornerShape(30.dp)) { Text(stringResource(R.string.motor_done_button), fontSize = 19.sp) }
            }
            else -> {
                Title(R.string.motor_setup_title)
                Text(stringResource(R.string.motor_setup_hint), Modifier.padding(top = 12.dp), color = StonePalette.Muted,
                    fontSize = 16.sp, textAlign = TextAlign.Center)
                OutlinedButton(onClick = onPickFolder, Modifier.fillMaxWidth().padding(top = 22.dp).height(56.dp),
                    shape = RoundedCornerShape(30.dp)) {
                    Text(if (folder.isEmpty()) stringResource(R.string.motor_pick_folder) else folderLabel(folder),
                        fontWeight = FontWeight.SemiBold)
                }
                QualityChoice(quality, audioDurationMs, onQuality, Modifier.padding(top = 18.dp))
                Button(onClick = onStart, enabled = folder.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp).height(58.dp),
                    shape = RoundedCornerShape(30.dp)) {
                    Text(stringResource(R.string.motor_start), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable private fun Title(text: Int) = Text(stringResource(text), Modifier.padding(top = 40.dp),
    color = StonePalette.Text, fontSize = 28.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)

/** Cine / Equilibrada / Eco, cada una con lo que ocupará la biblioteca. */
@Composable internal fun QualityChoice(quality: Int, audioDurationMs: Long, onQuality: (Int) -> Unit,
    modifier: Modifier = Modifier) {
    val labels = listOf(R.string.motor_quality_cinema to R.string.motor_quality_cinema_hint,
        R.string.motor_quality_balanced to R.string.motor_quality_balanced_hint,
        R.string.motor_quality_eco to R.string.motor_quality_eco_hint)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(StonePalette.Surface).padding(vertical = 6.dp)) {
        labels.forEachIndexed { id, (label, hint) ->
            Row(Modifier.fillMaxWidth().clickable { onQuality(id) }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(quality == id, { onQuality(id) }, colors = RadioButtonDefaults.colors(StonePalette.Yellow))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(label), color = StonePalette.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(hint), color = StonePalette.Muted, fontSize = 13.sp)
                }
                if (audioDurationMs > 0) Text("≈ " + MotorSpace.label(MotorSpace.estimate(audioDurationMs, id)),
                    color = StonePalette.Yellow, fontSize = 14.sp)
            }
        }
    }
}

/** El nombre que la persona reconoce: «Music/Stone» en vez del `content://` completo. */
internal fun folderLabel(folder: String): String = runCatching {
    DocumentsContract.getTreeDocumentId(folder.toUri()).substringAfter(':').ifEmpty { "/" }
}.getOrDefault(folder)

/** Selector de carpeta de destino: guarda el permiso de lectura y escritura para siempre. */
@Composable internal fun rememberMotorFolderPicker(context: Context, store: StoneSettingsStore?,
    onPicked: (String) -> Unit): ManagedActivityResultLauncher<Uri?, Uri?> =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        store?.setMotorFolder(uri.toString())
        onPicked(uri.toString())
    }
