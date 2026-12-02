package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.get
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.artwork.ArtworkLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Two colours of a cover: its upper part and its lower part (sky and horizon, for example). */
internal data class CoverColors(val top: Color, val bottom: Color)

internal val NoCoverColors = CoverColors(Color(0xFF1A1820), Color(0xFF121016))
private val PlayerFloor = Color(0xFF0B0B0D)

/**
 * Average colour of the top and bottom thirds, darkened so white text stays readable. Kept
 * saturated enough that a blue sky and an orange horizon still read as blue and orange.
 */
internal fun coverColors(bitmap: android.graphics.Bitmap): CoverColors {
    fun band(from: Float, to: Float): Color {
        var red = 0L; var green = 0L; var blue = 0L; var count = 0L
        val stepX = (bitmap.width / 24).coerceAtLeast(1)
        val startY = (bitmap.height * from).toInt()
        val endY = (bitmap.height * to).toInt().coerceAtMost(bitmap.height).coerceAtLeast(startY + 1)
        val stepY = ((endY - startY) / 8).coerceAtLeast(1)
        for (y in startY until endY step stepY) for (x in 0 until bitmap.width step stepX) {
            val pixel = bitmap[x, y]
            red += android.graphics.Color.red(pixel); green += android.graphics.Color.green(pixel)
            blue += android.graphics.Color.blue(pixel); count++
        }
        fun channel(sum: Long) = (sum / count.coerceAtLeast(1) / 255f * .6f).coerceIn(.04f, .32f)
        return Color(channel(red), channel(green), channel(blue))
    }
    return CoverColors(band(0f, .34f), band(.66f, 1f))
}

/** The current song's cover colours, animated between songs. */
@Composable internal fun rememberCoverColors(song: Song?): CoverColors {
    val context = LocalContext.current.applicationContext
    val colors by produceState(NoCoverColors, song?.id, song?.artworkSource, song?.modifiedMs, song?.isVideo) {
        value = withContext(Dispatchers.IO) {
            val current = song ?: return@withContext NoCoverColors
            val artwork = ArtworkLoader.load(context, current.artworkSource, current.modifiedMs)
                ?: if (current.isVideo) ArtworkLoader.loadVideoFrame(context, current.uri, current.modifiedMs).bitmap
                else null
            artwork?.let(::coverColors) ?: NoCoverColors
        }
    }
    val top by animateColorAsState(colors.top, tween(450), label = "cover-top")
    val bottom by animateColorAsState(colors.bottom, tween(450), label = "cover-bottom")
    return CoverColors(top, bottom)
}

/** Atmosphere behind the player: top colour, then the horizon colour, melting into black. */
internal fun CoverColors.backdrop(): Brush =
    Brush.verticalGradient(0f to top, .5f to bottom, .92f to PlayerFloor)
