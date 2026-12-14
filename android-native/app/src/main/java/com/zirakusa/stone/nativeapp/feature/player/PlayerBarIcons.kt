package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * The two icons of the player's bottom bar, drawn to match the reference: the equalizer as two
 * upright sliders with ring knobs, the queue as three lines under a loop arrow.
 */
internal object PlayerBarIcons {
    val Equalizer: ImageVector by lazy {
        icon("PlayerEqualizer") {
            stroke(2f) { moveTo(8.5f, 4f); verticalLineTo(6.5f); moveTo(8.5f, 11.5f); verticalLineTo(20f) }
            stroke(2.2f) { ring(8.5f, 9f) }
            stroke(2f) { moveTo(15.5f, 4f); verticalLineTo(12.5f); moveTo(15.5f, 17.5f); verticalLineTo(20f) }
            stroke(2.2f) { ring(15.5f, 15f) }
        }
    }

    val Queue: ImageVector by lazy {
        icon("PlayerQueue") {
            // The list sits a step back; the loop arrow is the bright part.
            stroke(2f, alpha = .7f) {
                moveTo(3.5f, 7f); horizontalLineTo(8f)
                moveTo(3.5f, 11.5f); horizontalLineTo(9f)
                moveTo(3.5f, 17f); horizontalLineTo(15.5f)
            }
            stroke(2f) {
                moveTo(20.5f, 9.5f); verticalLineTo(10f)
                quadTo(20.5f, 13f, 17.5f, 13f); horizontalLineTo(15f)
                quadTo(12f, 13f, 12f, 10f); verticalLineTo(9f)
                quadTo(12f, 6f, 15f, 6f); horizontalLineTo(21f)
                moveTo(19f, 4f); lineTo(21f, 6f); lineTo(19f, 8f)
            }
        }
    }

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.stroke(width: Float, alpha: Float = 1f, block: PathBuilder.() -> Unit) =
        path(fill = null, stroke = SolidColor(Color.Black), strokeAlpha = alpha, strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)

    private fun PathBuilder.ring(cx: Float, cy: Float, r: Float = 2.5f) {
        moveTo(cx - r, cy)
        arcToRelative(r, r, 0f, true, false, 2 * r, 0f)
        arcToRelative(r, r, 0f, true, false, -2 * r, 0f)
        close()
    }
}
