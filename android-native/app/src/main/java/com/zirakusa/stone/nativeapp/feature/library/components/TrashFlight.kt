package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.ui.system.ImmersiveWindowEffect
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/** Dónde está la papelera en pantalla. La barra de acciones la mide; el diálogo de borrado la lee al confirmar. */
class BinAnchor {
    var center: Offset? = null
}

/**
 * Diálogo «Borrar» de la selección. Al confirmar, unas burbujas vuelan desde el botón hasta la papelera de la
 * barra de abajo y solo entonces se borra. Si la papelera aún no está medida, borra de inmediato.
 */
@Composable internal fun DeleteSelectionDialog(count: Int, bin: BinAnchor, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var flying by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf<Offset?>(null) }
    var bubbles by remember { mutableStateOf<List<TrashBubble>>(emptyList()) }
    val flight = remember { Animatable(0f) }
    val unit = with(LocalDensity.current) { 1.dp.toPx() }
    val confirmed by rememberUpdatedState(onConfirm)

    LaunchedEffect(flying) {
        if (!flying) return@LaunchedEffect
        flight.animateTo(1f, tween(TrashFlight.DURATION_MS, easing = LinearEasing))
        confirmed()
    }

    Dialog(onDismissRequest = { if (!flying) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clickable(enabled = !flying, onClick = onDismiss), contentAlignment = Alignment.Center) {
            Surface(
                Modifier.padding(24.dp).widthIn(max = 420.dp).pointerInput(Unit) { detectTapGestures { } },
                shape = AlertDialogDefaults.shape, color = AlertDialogDefaults.containerColor,
                tonalElevation = AlertDialogDefaults.TonalElevation,
            ) {
                Column(Modifier.padding(24.dp)) {
                    ImmersiveWindowEffect()
                    Text(stringResource(R.string.delete), style = MaterialTheme.typography.headlineSmall,
                        color = AlertDialogDefaults.titleContentColor)
                    Text(pluralStringResource(R.plurals.delete_selected_message, count, count),
                        style = MaterialTheme.typography.bodyMedium, color = AlertDialogDefaults.textContentColor,
                        modifier = Modifier.padding(top = 16.dp))
                    Row(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss, enabled = !flying) { Text(stringResource(R.string.cancel)) }
                        TextButton(
                            onClick = {
                                val start = from
                                val end = bin.center
                                if (start == null || end == null) confirmed()
                                else {
                                    bubbles = TrashFlight.plan(start.x, start.y, end.x, end.y, unit)
                                    flying = true
                                }
                            },
                            enabled = !flying,
                            modifier = Modifier.onGloballyPositioned { from = it.boundsInRoot().center },
                        ) { Text(stringResource(R.string.delete)) }
                    }
                }
            }
            if (bubbles.isNotEmpty()) TrashBubbleLayer(bubbles, { flight.value }, StonePalette.Yellow, unit)
        }
    }
}

/** Dibuja las burbujas sobre la ventana del diálogo. [progress] se lee al dibujar, sin recomponer. */
@Composable internal fun TrashBubbleLayer(bubbles: List<TrashBubble>, progress: () -> Float, tint: Color, unit: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val p = progress()
        bubbles.forEach { b ->
            val f = TrashFlight.frame(b, p) ?: return@forEach
            val c = Offset(f.x, f.y)
            drawCircle(tint.copy(alpha = 0.18f * f.alpha), f.radius, c)
            drawCircle(tint.copy(alpha = 0.85f * f.alpha), f.radius, c, style = Stroke(1.2f * unit))
            drawCircle(Color.White.copy(alpha = 0.7f * f.alpha), f.radius * 0.28f,
                Offset(f.x - f.radius * 0.35f, f.y - f.radius * 0.35f))
        }
    }
}
