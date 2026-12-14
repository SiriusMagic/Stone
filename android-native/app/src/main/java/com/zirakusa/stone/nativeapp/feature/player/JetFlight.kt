package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/** Time the jet takes to go round Play; the trail fades for another 30 % after it lands. */
private const val FLIGHT_MS = 1550
private const val TRAIL = .3f

/**
 * The jet that flies from the previous or next button over Play and lands back on its button.
 * Only drawing: the song changes the moment the button is tapped, not when the jet lands.
 */
internal class JetFlight(private val scope: CoroutineScope, private val reducedMotion: Boolean) {
    /** 0–1 while flying, up to 1 + [TRAIL] while the trail fades. */
    private val time = Animatable(0f)
    private var job: Job? = null
    var direction by mutableIntStateOf(0); private set
    private var path by mutableStateOf<JetFlightPath?>(null)
    private var dome = 1f
    var previousCentre = Offset.Zero
    var nextCentre = Offset.Zero
    var playCentre = Offset.Zero

    /** True while the jet of that button is in the air (its button then shows no jet). */
    fun flying(dir: Int) = direction == dir && time.value < 1f

    fun launch(dir: Int, dome: Float) {
        if (reducedMotion || playCentre == Offset.Zero) return
        this.dome = dome
        path = JetFlightPath.build(if (dir > 0) nextCentre else previousCentre, playCentre, dome, dir)
        direction = dir
        job?.cancel()
        job = scope.launch {
            time.snapTo(0f)
            time.animateTo(1f + TRAIL, tween((FLIGHT_MS * (1f + TRAIL)).toInt(), easing = LinearEasing))
            direction = 0
        }
    }

    /** Play grows a little while the jet passes just in front of it. */
    val playScale: Float get() {
        if (direction == 0) return 1f
        val t = ease(time.value.coerceAtMost(1f))
        return if (t in .87f..1f) 1f + .12f * sin((t - .87f) / .13f * PI.toFloat()) else 1f
    }

    fun DrawScope.drawFlight() {
        val route = path ?: return
        if (direction == 0) return
        val now = time.value
        val head = ease(now.coerceAtMost(1f))
        val tail = ease((now - TRAIL).coerceIn(0f, 1f))
        val dot = 2.1.dp.toPx()
        // Trail: dots from the tail to the jet, fainter the older they are.
        val steps = 40
        for (k in 0..steps) {
            val f = tail + (head - tail) * k / steps
            drawCircle(StonePalette.Yellow.copy(alpha = .45f * k / steps), dot, route.at(f).first)
        }
        if (now >= 1f) return
        val (at, angle) = route.at(head)
        val altitude = ((route.start.y - at.y) / dome).coerceIn(0f, 1f)
        drawJet(at, 1f + altitude * .14f, if (direction > 0) angle else angle + PI.toFloat(), flip = direction < 0,
            body = lerp(StonePalette.Yellow, Color.White, .25f), flame = .35f + .65f * sin(now * PI).toFloat())
    }

    private fun ease(t: Float) = if (t < .5f) 2f * t * t else 1f - (-2f * t + 2f).pow(2) / 2f
}

@Composable internal fun rememberJetFlight(): JetFlight {
    val scope = rememberCoroutineScope()
    val reduced = com.zirakusa.stone.nativeapp.feature.player.lyrics.rememberReducedMotion()
    return remember(scope, reduced) { JetFlight(scope, reduced) }
}

/** Draws the flight above everything in the row, Play included. */
internal fun Modifier.jetFlightLayer(flight: JetFlight): Modifier = drawWithContent {
    drawContent()
    with(flight) { drawFlight() }
}

/** The jet resting on the previous (pointing left) or next button; hidden while it flies. */
@Composable internal fun JetIcon(label: String, flip: Boolean, hidden: Boolean) {
    Canvas(Modifier.size(34.dp).semantics { contentDescription = label }) {
        if (!hidden) drawJet(Offset(size.width / 2, size.height / 2), 1f, 0f, flip, StonePalette.Yellow, 0f)
    }
}

/** A small fighter jet pointing right (left if [flip]), about 34 dp long at [scale] 1. */
private fun DrawScope.drawJet(centre: Offset, scale: Float, angle: Float, flip: Boolean, body: Color, flame: Float) {
    val u = 34.dp.toPx() / 37f * scale
    translate(centre.x, centre.y) {
        rotate((angle * 180f / PI).toFloat(), Offset.Zero) {
            scale(if (flip) -u else u, u, Offset.Zero) {
                if (flame > .05f) drawPath(shape(-16f, -2.2f, -16f - 11f * flame, 0f, -16f, 2.2f),
                    StonePalette.Afterburner.copy(alpha = flame.coerceIn(0f, 1f)))
                drawPath(shape(-14f, -1f, -18f, -9f, -11f, -9f, -7f, -1f), body)
                drawPath(shape(19f, .5f, 6f, -3.5f, -15f, -3.2f, -17f, 2.5f, 8f, 3.2f), body)
                drawPath(shape(4f, .5f, -9f, 7.5f, -13f, 7.5f, -6f, .5f), body)
                drawOval(StonePalette.OnAccent, Offset(-1.2f, -4.1f), Size(10.4f, 3.4f))
            }
        }
    }
}

private fun shape(vararg xy: Float) = Path().apply {
    moveTo(xy[0], xy[1])
    for (k in 2 until xy.size step 2) lineTo(xy[k], xy[k + 1])
    close()
}
