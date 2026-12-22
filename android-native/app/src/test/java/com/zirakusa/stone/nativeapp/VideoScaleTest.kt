package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.feature.player.video.StoneVideoView
import com.zirakusa.stone.nativeapp.feature.player.video.VideoScale
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoScaleTest {
    @Test fun automaticScaleFillsHorizontalSourcesAndFitsVerticalSources() {
        assertEquals(VideoScale.ZOOM, VideoScale.AUTO.resolve(1920, 1080, false))
        assertEquals(VideoScale.FIT, VideoScale.AUTO.resolve(1080, 1920, true))
        assertEquals(VideoScale.ZOOM, VideoScale.AUTO.resolve(0, 0, true))
        assertEquals(VideoScale.FIT, VideoScale.AUTO.resolve(0, 0, false))
    }

    @Test fun scaleButtonCyclesThroughZoomFillAndFit() {
        assertEquals(VideoScale.ZOOM, VideoScale.AUTO.next())
        assertEquals(VideoScale.FILL, VideoScale.ZOOM.next())
        assertEquals(VideoScale.WIDE, VideoScale.FILL.next())
        assertEquals(VideoScale.CLASSIC, VideoScale.WIDE.next())
        assertEquals(VideoScale.FIT, VideoScale.CLASSIC.next())
        assertEquals(VideoScale.ZOOM, VideoScale.FIT.next())
    }

    @Test fun fillStretchesAndZoomPreservesAspectRatio() {
        assertEquals(StoneVideoView.RESIZE_MODE_FILL, VideoScale.FILL.resizeMode)
        assertEquals(StoneVideoView.RESIZE_MODE_ZOOM, VideoScale.ZOOM.resizeMode)
        val fit = StoneVideoView::fitted
        // 16:9 video on a 1080×1920 portrait screen.
        assertEquals(1080 to 607, fit(1080, 1920, 1920, 1080, StoneVideoView.RESIZE_MODE_FIT))
        assertEquals(3413 to 1920, fit(1080, 1920, 1920, 1080, StoneVideoView.RESIZE_MODE_ZOOM))
        assertEquals(1080 to 1920, fit(1080, 1920, 1920, 1080, StoneVideoView.RESIZE_MODE_FILL))
        // Vertical video on a landscape screen: bands left and right.
        assertEquals(405 to 720, fit(1280, 720, 1080, 1920, StoneVideoView.RESIZE_MODE_FIT))
    }

    /** 16:9 and 4:3 force the shape (a 4:3 video shown as 16:9 and back), whole and centred with bands. */
    @Test fun ratioScalesForceTheShapeAndKeepThePictureWhole() {
        assertEquals(VideoScale.WIDE, VideoScale.fromKey("16:9"))
        assertEquals(VideoScale.CLASSIC, VideoScale.fromKey("4:3"))
        val fit = StoneVideoView::fitted
        // A 640×480 (4:3) video forced to 16:9 on a 1920×1080 landscape screen fills it exactly.
        assertEquals(1920 to 1080, fit(1920, 1080, 640, 480, VideoScale.WIDE.resizeMode))
        // A 1920×1080 video forced to 4:3 on the same screen: bands on the sides.
        assertEquals(1440 to 1080, fit(1920, 1080, 1920, 1080, VideoScale.CLASSIC.resizeMode))
        // On a portrait screen the forced shape fits by width.
        assertEquals(1080 to 607, fit(1080, 1920, 640, 480, VideoScale.WIDE.resizeMode))
        assertEquals(1080 to 810, fit(1080, 1920, 1920, 1080, VideoScale.CLASSIC.resizeMode))
    }
}
