package com.zirakusa.stone.nativeapp.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Un corazoncito del estallido: sale del centro hacia arriba, cae un poco, gira y se desvanece. Reglas puras. */
class FloatingHeart(
    var x: Float, var y: Float, val vx: Float, var vy: Float,
    val scale: Float, var alpha: Float, var rotation: Float, val color: Color,
    var age: Int = 0, val maxAge: Int = 26,
) {
    /** Un paso (~16 ms). False cuando ya se apagó y hay que quitarlo. */
    fun step(): Boolean {
        age++
        if (age >= maxAge) return false
        x += vx; y += vy; vy += GRAVITY; rotation += 1.5f
        alpha = 1f - age.toFloat() / maxAge
        return true
    }

    companion object {
        const val GRAVITY = 0.08f
        val COLORS = listOf(Color(0xFFFF2E4C), Color(0xFFFF5A1F), Color(0xFFFF8596), Color(0xFFFFA96B))

        /** Diez corazones en abanico hacia arriba (entre −153° y −27°). */
        fun burst(random: Random = Random.Default): List<FloatingHeart> = List(10) { i ->
            val angle = -PI * 0.85 + i / 9.0 * PI * 0.7
            val speed = 2.2f + random.nextFloat() * 2.2f
            FloatingHeart(0f, 0f, (cos(angle) * speed).toFloat(), (sin(angle) * speed - 1.2f).toFloat(),
                0.45f + random.nextFloat() * 0.35f, 1f, random.nextFloat() * 24f - 12f, COLORS[i % COLORS.size],
                maxAge = 24 + random.nextInt(10))
        }
    }
}

private fun heartPath(): Path = Path().apply {
    moveTo(0f, 7f)
    cubicTo(-8f, 1f, -12f, -4f, -12f, -8f)
    cubicTo(-12f, -12f, -8.5f, -15f, -5f, -15f)
    cubicTo(-2.5f, -15f, -1f, -13.5f, 0f, -11.5f)
    cubicTo(1f, -13.5f, 2.5f, -15f, 5f, -15f)
    cubicTo(8.5f, -15f, 12f, -12f, 12f, -8f)
    cubicTo(12f, -4f, 8f, 1f, 0f, 7f)
    close()
}

/**
 * Corazón de «Favorito» que rebota al marcarlo y suelta un estallido de corazoncitos. Ocupa lo mismo que un
 * botón de icono (48 dp); el estallido se dibuja por fuera sin mover nada. Al quitar el favorito, solo vuelve a su tamaño.
 */
@Composable fun BurstHeartButton(
    liked: Boolean,
    onToggle: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 24.dp,
    activeColor: Color = Color(0xFFFF2E4C),
    inactiveColor: Color = Color(0xFF9CA3AF),
) {
    val iconScale by animateFloatAsState(if (liked) 1.16f else 1f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow), label = "heartBounce")
    val particles = remember { ArrayList<FloatingHeart>() }
    var frame by remember { mutableIntStateOf(0) }
    var bursts by remember { mutableIntStateOf(0) }
    val path = remember { heartPath() }

    LaunchedEffect(bursts) {
        if (bursts == 0) return@LaunchedEffect
        particles += FloatingHeart.burst()
        while (particles.isNotEmpty()) {
            withFrameNanos { }
            particles.removeAll { !it.step() }
            frame++ // el lienzo lee el contador: así se vuelve a pintar en cada paso
        }
    }

    Box(modifier.size(48.dp).toggleable(liked, enabled = enabled, role = Role.Checkbox,
        interactionSource = remember { MutableInteractionSource() }, indication = null) {
        onToggle()
        if (it) bursts++
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (frame < 0) return@Canvas
            // Los pasos van en unidades de ~0,4 dp (unos 40 dp de recorrido) y cada corazoncito mide unos 7 dp.
            val step = density * 0.4f
            particles.forEach { p ->
                translate(center.x + p.x * step, center.y + p.y * step) {
                    rotate(p.rotation, Offset.Zero) {
                        scale(p.scale * density * 0.5f, Offset.Zero) { drawPath(path, p.color.copy(alpha = p.alpha.coerceIn(0f, 1f))) }
                    }
                }
            }
        }
        Icon(if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription,
            Modifier.size(iconSize).scale(iconScale), tint = if (liked) activeColor else inactiveColor)
    }
}
