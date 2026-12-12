package com.zirakusa.stone.nativeapp.feature.motor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.core.MotorStatus
import com.zirakusa.stone.core.MotorStatus.Kind
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionState
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.delay

private val ErrorRed = Color(0xFFFF6B6B)

private fun nowMs() = System.nanoTime() / 1_000_000

/** Estado de la conversión ahora: avanzando, sin avance, en pausa, con error o con canciones que fallaron. */
@Composable fun rememberMotorKind(state: ConversionState): Kind {
    var now by remember { mutableLongStateOf(nowMs()) }
    LaunchedEffect(state.running) { while (state.running) { delay(5_000); now = nowMs() } }
    val since = if (state.updatedAt == 0L) 0L else (maxOf(now, nowMs()) - state.updatedAt).coerceAtLeast(0)
    return MotorStatus.of(state.phase.name, state.failed, since, state.empty)
}

/**
 * Tarjeta con la barra de progreso y lo que pasa de verdad: «Convirtiendo 12 de 340 · 35 %», la canción de ahora,
 * «Sin avance desde hace 2 min», «En pausa» o «Se detuvo» con su motivo. [onHide] null = sin botón de cerrar.
 */
@Composable fun MotorStatusCard(state: ConversionState, kind: Kind, modifier: Modifier = Modifier,
    onOpen: (() -> Unit)? = null, onPause: () -> Unit, onRetry: () -> Unit, onHide: (() -> Unit)? = null) {
    if (kind == Kind.HIDDEN) return
    val percent = MotorStatus.percent(state.progress)
    val accent = when (kind) { Kind.FAILED -> ErrorRed; Kind.STALLED, Kind.PROBLEMS, Kind.EMPTY -> Color(0xFFFFB74D) else -> StonePalette.Yellow }
    val icon = when (kind) {
        Kind.FAILED -> Icons.Default.ErrorOutline
        Kind.STALLED -> Icons.Default.HourglassTop
        Kind.PAUSED -> Icons.Default.PauseCircle
        Kind.PROBLEMS, Kind.EMPTY -> Icons.Default.WarningAmber
        else -> Icons.Default.Sync
    }
    val title = when (kind) {
        Kind.INDEXING -> stringResource(R.string.motor_indexing)
        Kind.WORKING, Kind.STALLED -> stringResource(if (state.phase == ConversionState.Phase.COMPRESSING)
            R.string.motor_status_compressing else R.string.motor_status_working, (state.done + 1).coerceAtMost(state.total), state.total, percent)
        Kind.PAUSED -> stringResource(R.string.motor_status_paused)
        Kind.FAILED -> stringResource(R.string.motor_status_failed)
        Kind.PROBLEMS -> stringResource(R.string.motor_status_problems, state.failed)
        Kind.EMPTY -> stringResource(R.string.motor_status_empty)
        Kind.HIDDEN -> ""
    }
    val detail = when (kind) {
        Kind.STALLED -> stringResource(R.string.motor_status_stalled, ((nowMs() - state.updatedAt) / 1000).toInt())
        Kind.FAILED -> stringResource(R.string.motor_error_reason,
            state.error.ifBlank { stringResource(R.string.motor_error_unknown) })
        Kind.PROBLEMS -> state.problems.lastOrNull()?.let { "${it.title}: ${it.reason}" }.orEmpty()
        Kind.PAUSED -> stringResource(R.string.motor_converting_count, state.done, state.total)
        Kind.EMPTY -> com.zirakusa.stone.nativeapp.data.library.convert.ConversionService.emptyReason(
            androidx.compose.ui.platform.LocalContext.current, state)
        else -> state.title.takeIf { it.isNotBlank() }?.let { stringResource(R.string.motor_status_now, it) }.orEmpty()
    }
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(StonePalette.Surface)
        .let { if (onOpen != null) it.clickable(onClick = onOpen) else it }.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Gira solo mientras de verdad avanza; quieto si está atascado, en pausa o con error.
            val spin = if (kind == Kind.WORKING || kind == Kind.INDEXING) {
                val turn = androidx.compose.animation.core.rememberInfiniteTransition(label = "motor-status")
                turn.animateFloat(0f, -360f, androidx.compose.animation.core.infiniteRepeatable(
                    androidx.compose.animation.core.tween(1400, easing = androidx.compose.animation.core.LinearEasing)),
                    label = "giro").value
            } else 0f
            Icon(icon, null, Modifier.size(20.dp).rotate(spin), tint = accent)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(title, color = StonePalette.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail.isNotEmpty()) Text(detail, color = if (kind == Kind.FAILED) accent else StonePalette.Muted,
                    fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            when (kind) {
                Kind.WORKING, Kind.INDEXING, Kind.STALLED ->
                    TextButton(onClick = onPause) { Text(stringResource(R.string.motor_pause), color = accent) }
                Kind.PAUSED -> TextButton(onClick = onRetry) { Text(stringResource(R.string.motor_resume), color = accent) }
                Kind.FAILED, Kind.PROBLEMS, Kind.EMPTY ->
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.motor_retry), color = accent) }
                Kind.HIDDEN -> Unit
            }
            if (onHide != null) IconButton(onClick = onHide, Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, stringResource(R.string.motor_hide), tint = StonePalette.Muted)
            }
        }
        if (kind == Kind.WORKING || kind == Kind.INDEXING || kind == Kind.STALLED || kind == Kind.PAUSED) {
            val bar = Modifier.fillMaxWidth().padding(top = 8.dp, end = 10.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
            if (kind == Kind.INDEXING) LinearProgressIndicator(bar, color = accent, trackColor = StonePalette.Background)
            else LinearProgressIndicator(progress = { state.progress }, bar, color = accent,
                trackColor = StonePalette.Background)
        }
    }
}

/** Lista de canciones que fallaron, cada una con el motivo que dio el motor. */
@Composable fun MotorProblems(state: ConversionState, modifier: Modifier = Modifier) {
    if (state.problems.isEmpty()) return
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.motor_problems_title), color = StonePalette.Yellow, fontWeight = FontWeight.Bold)
        state.problems.asReversed().forEach { p ->
            Column {
                Text(p.title, color = StonePalette.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.reason.ifBlank { stringResource(R.string.motor_error_unknown) }, color = StonePalette.Muted,
                    fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
