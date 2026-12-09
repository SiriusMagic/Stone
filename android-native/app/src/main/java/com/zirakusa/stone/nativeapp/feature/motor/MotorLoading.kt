package com.zirakusa.stone.nativeapp.feature.motor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.ConversionState
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.delay

/** La pantalla de carga: un disco que gira, barras que bailan, el porcentaje y frases que cambian. */
@Composable internal fun MotorLoading(state: ConversionState) {
    val spin = rememberInfiniteTransition(label = "motor")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "disco")
    val progress by animateFloatAsState(state.progress, tween(400), label = "avance")
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = 28.dp).size(190.dp), contentAlignment = Alignment.Center) {
            Vinyl(Modifier.size(190.dp).rotate(angle), progress)
        }
        DancingBars(Modifier.padding(top = 22.dp))
        Text(if (state.phase == ConversionState.Phase.INDEXING) stringResource(R.string.motor_indexing)
            else "${(progress * 100).toInt()} %", Modifier.padding(top = 16.dp),
            color = StonePalette.Yellow, fontSize = 40.sp, fontWeight = FontWeight.Black)
        LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().padding(top = 10.dp).height(8.dp)
            .clip(RoundedCornerShape(4.dp)), color = StonePalette.Yellow, trackColor = StonePalette.Surface)
        if (state.total > 0) Text(stringResource(if (state.phase == ConversionState.Phase.COMPRESSING)
            R.string.motor_compressing_count else R.string.motor_converting_count, state.done, state.total),
            Modifier.padding(top = 12.dp), color = StonePalette.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(state.title, Modifier.padding(top = 4.dp), color = StonePalette.Muted, fontSize = 15.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        FunPhrase(Modifier.padding(top = 18.dp))
    }
}

/** Disco de vinilo: surcos, una etiqueta amarilla y un arco que se llena con el avance. */
@Composable private fun Vinyl(modifier: Modifier, progress: Float) {
    val yellow = StonePalette.Yellow
    Canvas(modifier) {
        val r = size.minDimension / 2
        drawCircle(Color(0xFF111114), r)
        for (i in 1..7) drawCircle(Color.White.copy(alpha = .06f), r * (0.45f + i * 0.07f), style = Stroke(1.5f))
        drawArc(yellow.copy(alpha = .9f), -90f, 360f * progress, false, Offset(6f, 6f),
            androidx.compose.ui.geometry.Size(size.width - 12f, size.height - 12f), style = Stroke(10f))
        drawCircle(yellow, r * 0.32f)
        drawCircle(Color(0xFF111114), r * 0.06f)
        drawCircle(Color.White.copy(alpha = .35f), r * 0.08f, Offset(center.x + r * 0.16f, center.y - r * 0.12f))
    }
}

/** Cinco barras de ecualizador que suben y bajan a destiempo. */
@Composable private fun DancingBars(modifier: Modifier) {
    val bars = rememberInfiniteTransition(label = "barras")
    Row(modifier.height(36.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        listOf(520, 380, 610, 450, 330).forEach { ms ->
            val h by bars.animateFloat(0.2f, 1f, infiniteRepeatable(tween(ms, easing = FastOutSlowInEasing),
                RepeatMode.Reverse), label = "barra$ms")
            Box(Modifier.width(8.dp).height(36.dp * h).clip(RoundedCornerShape(4.dp)).background(StonePalette.Yellow))
        }
    }
}

/** Una frase graciosa distinta cada 3 segundos. */
@Composable private fun FunPhrase(modifier: Modifier) {
    val phrases = stringArrayResource(R.array.motor_phrases)
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(phrases.size) { while (true) { delay(3000); index = (index + 1) % phrases.size } }
    AnimatedContent(index, transitionSpec = { fadeIn(tween(400)) togetherWith fadeOut(tween(300)) }, label = "frase") {
        Text(phrases[it], modifier, color = StonePalette.Text, fontSize = 17.sp, textAlign = TextAlign.Center)
    }
}
