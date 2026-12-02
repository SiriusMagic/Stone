package com.zirakusa.stone.nativeapp.playback

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.zirakusa.stone.nativeapp.ui.theme.StoneAccent
import com.zirakusa.stone.nativeapp.ui.theme.StoneLook

/** Colours and states of the home-screen widget, kept apart from RemoteViews so they can be tested. */
internal object WidgetLook {
    private val Base = Color(0xFF121216)
    val OnAccent = Color(0xFF0A0A0E).toArgb()
    /** Card translucency (0-255): dark enough to read, light enough to feel like glass. */
    const val CARD_ALPHA = 232

    /** The accent chosen in Personalizado, from its saved keys (the UI may not be running). */
    fun accent(key: String, customHex: String): Int {
        val accent = StoneAccent.from(key)
        val color = if (accent == StoneAccent.CUSTOM) StoneLook.parseHex(customHex) ?: StoneAccent.GOLD.color else accent.color
        return color.toArgb()
    }

    /** Dark card, softly tinted by the cover's colour when there is one. */
    fun card(coverTone: Color?): Int =
        (coverTone?.copy(alpha = .45f)?.compositeOver(Base) ?: Base).toArgb()

    /** Nothing loaded: only a play button that opens Stone; no previous/next/favourite to fail. */
    fun idle(hasPlayer: Boolean, itemCount: Int): Boolean = !hasPlayer || itemCount == 0

    /** Square, centre-cropped cover with rounded corners ([radius] of the side, 16 dp on a 56 dp tile). */
    fun roundedCover(source: Bitmap, side: Int = 256, radius: Float = 16f / 56f): Bitmap {
        val crop = minOf(source.width, source.height).coerceAtLeast(1)
        val square = Bitmap.createBitmap(source, (source.width - crop) / 2, (source.height - crop) / 2, crop, crop)
        val scaled = square.scale(side, side)
        val output = createBitmap(side, side)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(output).drawRoundRect(RectF(0f, 0f, side.toFloat(), side.toFloat()), side * radius, side * radius, paint)
        return output
    }
}
