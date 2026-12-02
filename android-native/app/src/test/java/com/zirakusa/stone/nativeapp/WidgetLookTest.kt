package com.zirakusa.stone.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.zirakusa.stone.nativeapp.playback.WidgetLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "es-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetLookTest {
    @Test fun playUsesTheAccentChosenInPersonalizado() {
        assertEquals(0xFFF5C518.toInt(), WidgetLook.accent("gold", ""))
        assertEquals(0xFF3FA7FF.toInt(), WidgetLook.accent("custom", "#3FA7FF"))
        // A broken custom colour falls back to gold instead of an invisible button.
        assertEquals(0xFFF5C518.toInt(), WidgetLook.accent("custom", "nope"))
    }

    @Test fun nothingLoadedShowsOnlyTheOpenButton() {
        assertTrue(WidgetLook.idle(hasPlayer = false, itemCount = 0))
        assertTrue(WidgetLook.idle(hasPlayer = true, itemCount = 0))
        assertFalse(WidgetLook.idle(hasPlayer = true, itemCount = 3))
    }

    @Test fun theCardIsDarkAndTintedByTheCover() {
        val plain = WidgetLook.card(null)
        val tinted = WidgetLook.card(androidx.compose.ui.graphics.Color(0xFF1B2A55))
        assertNotEquals(plain, tinted)
        // Still dark: white text keeps its contrast.
        assertTrue(Color.red(tinted) < 60 && Color.green(tinted) < 60 && Color.blue(tinted) < 80)
    }

    @Test fun coversAreSquareWithRoundedCorners() {
        val source = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val cover = WidgetLook.roundedCover(source)
        assertEquals(256, cover.width); assertEquals(256, cover.height)
        assertEquals(0, Color.alpha(cover.getPixel(0, 0)))
        assertEquals(255, Color.alpha(cover.getPixel(128, 128)))
    }

    @Test fun layoutKeepsCoverTitleArtistAndFourControls() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val host = FrameLayout(context)
        val widget = LayoutInflater.from(context).inflate(R.layout.widget_player, host, false)
        widget.findViewById<ImageView>(R.id.widget_bg).apply {
            setColorFilter(WidgetLook.card(androidx.compose.ui.graphics.Color(0xFF1B2A55))); imageAlpha = WidgetLook.CARD_ALPHA
        }
        widget.findViewById<ImageView>(R.id.widget_play_circle).setColorFilter(WidgetLook.accent("gold", ""))
        widget.findViewById<ImageView>(R.id.widget_play).setColorFilter(WidgetLook.OnAccent)
        widget.findViewById<TextView>(R.id.widget_title).text = "After Dark"
        widget.findViewById<TextView>(R.id.widget_artist).text = "Mr.Kitty"
        for (id in listOf(R.id.widget_cover, R.id.widget_title, R.id.widget_artist, R.id.widget_prev, R.id.widget_play,
            R.id.widget_next, R.id.widget_favorite, R.id.widget_mascot))
            assertEquals(View.VISIBLE, widget.findViewById<View>(id).visibility)
        val density = context.resources.displayMetrics.density
        host.addView(widget, FrameLayout.LayoutParams((320 * density).toInt(), (150 * density).toInt()))
        host.measure(View.MeasureSpec.makeMeasureSpec((320 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((150 * density).toInt(), View.MeasureSpec.EXACTLY))
        host.layout(0, 0, host.measuredWidth, host.measuredHeight)
        val image = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
        image.eraseColor(0xFF3A5A40.toInt()) // a wallpaper-like backdrop to judge the translucency
        host.draw(android.graphics.Canvas(image))
        image.captureRoboImage("build/screenshots/stone-widget.png")
    }
}
