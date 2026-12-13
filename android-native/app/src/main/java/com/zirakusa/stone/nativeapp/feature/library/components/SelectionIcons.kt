package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** "Compartir": a letter whose flap opens while it is pressed (and does one small open-and-close when it appears). */
@Composable internal fun LetterEnvelopeIcon(isOpen: Boolean, tint: Color, fold: Color, modifier: Modifier = Modifier) {
    // 1f = flap up (open), 0f = flap down (closed).
    val open by animateFloatAsState(if (isOpen) 1f else 0f,
        spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow), label = "letterOpen")
    Canvas(modifier.size(28.dp)) {
        val w = size.width
        val h = size.height
        val bodyTop = h * 0.36f
        val bodyBottom = h * 0.88f
        val left = w * 0.1f
        val right = w * 0.9f
        val midX = w * 0.5f
        drawRoundRect(tint, Offset(left, bodyTop), Size(right - left, bodyBottom - bodyTop), CornerRadius(3.dp.toPx()))
        val flapTipY = bodyTop + h * 0.28f * (1f - open) - h * 0.24f * open
        drawPath(Path().apply { moveTo(left, bodyTop); lineTo(midX, flapTipY); lineTo(right, bodyTop); close() },
            if (open > 0.5f) tint.copy(alpha = 0.72f) else tint)
        if (open < 0.5f) drawPath(Path().apply {
            moveTo(left + 1.5f, bodyTop + 1f); lineTo(midX, bodyBottom - 2f); lineTo(right - 1.5f, bodyTop + 1f)
        }, fold, style = Stroke(1.6.dp.toPx()))
    }
}

/** "Borrar": the same bin as always; it tilts and shrinks a little while pressed. */
@Composable internal fun AnimatedBinIcon(pressed: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val tilt by animateFloatAsState(if (pressed) -14f else 0f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "binTilt")
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "binScale")
    Icon(Icons.Default.Delete, null, tint = tint,
        modifier = modifier.size(28.dp).graphicsLayer { rotationZ = tilt; scaleX = scale; scaleY = scale })
}
