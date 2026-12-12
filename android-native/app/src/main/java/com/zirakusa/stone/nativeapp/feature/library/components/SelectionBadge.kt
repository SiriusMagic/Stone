package com.zirakusa.stone.nativeapp.feature.library.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.zirakusa.stone.nativeapp.ui.theme.StonePalette

/**
 * Selection mark on a card: a round badge; when picked, a yellow arc hugs its top half (the «check hug» of the
 * CSS card shape), growing in. Drawn with Canvas, so it works on every Android version Stone supports.
 */
@Composable internal fun SelectionCheck(checked: Boolean, modifier: Modifier = Modifier) {
    val hug by animateFloatAsState(if (checked) 180f else 0f, label = "selection-hug")
    val fill by animateColorAsState(if (checked) StonePalette.Yellow else Color(0x66000000), label = "selection-fill")
    val edge by animateColorAsState(if (checked) StonePalette.Yellow else Color(0xCCFFFFFF), label = "selection-edge")
    Box(modifier.size(36.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(36.dp)) {
            val badge = 28.dp.toPx()
            val gap = 3.dp.toPx()
            val stroke = 2.dp.toPx()
            val radius = badge / 2 + gap
            val center = Offset(size.width / 2, size.height / 2)
            if (hug > 0f) drawArc(
                color = StonePalette.Yellow, startAngle = 180f, sweepAngle = hug, useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius), size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round))
        }
        Box(Modifier.size(28.dp).background(fill, CircleShape).border(2.dp, edge, CircleShape), contentAlignment = Alignment.Center) {
            if (checked) Icon(Icons.Default.Check, null, tint = StonePalette.OnAccent, modifier = Modifier.size(18.dp))
        }
    }
}
