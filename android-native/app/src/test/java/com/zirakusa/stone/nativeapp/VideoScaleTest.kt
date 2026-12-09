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
        assertEquals(VideoScale.FIT, VideoScale.FILL.next())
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
}
