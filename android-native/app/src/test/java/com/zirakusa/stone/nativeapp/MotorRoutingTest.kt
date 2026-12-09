package com.zirakusa.stone.nativeapp

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.zirakusa.stone.nativeapp.playback.motor.MotorRouting
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Music queues go to the Rust engine; video queues must stay on ExoPlayer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotorRoutingTest {
    private fun item(uri: String, type: Int? = null) = MediaItem.Builder().setMediaId("local:$uri").setUri(uri)
        .setMediaMetadata(MediaMetadata.Builder().setMediaType(type).build()).build()

    @Test fun songsAreNotVideo() {
        assertFalse(MotorRouting.isVideo(item("content://media/external/audio/media/12")))
        assertFalse(MotorRouting.isVideo(item("file:///sdcard/Music/canción.flac", MediaMetadata.MEDIA_TYPE_MUSIC)))
    }

    @Test fun videosAreRecognised() {
        assertTrue(MotorRouting.isVideo(item("content://media/external/video/media/7")))
        assertTrue(MotorRouting.isVideo(item("file:///sdcard/Movies/clip.MP4")))
        assertTrue(MotorRouting.isVideo(item("content://x/1", MediaMetadata.MEDIA_TYPE_VIDEO)))
        assertTrue(MotorRouting.isVideoUri("content://x/2", "video/mp4"))
    }
}
