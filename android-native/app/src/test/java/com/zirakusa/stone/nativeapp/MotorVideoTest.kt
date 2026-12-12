package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.playback.motor.MotorVideo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The engine plays everything; these rules say what is a video and which containers it reads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotorVideoTest {
    @Test fun songsAreNotVideo() {
        assertFalse(MotorVideo.isVideoUri("content://media/external/audio/media/12"))
        assertFalse(MotorVideo.isVideoUri("file:///sdcard/Music/canción.flac"))
        assertFalse(MotorVideo.isVideoUri("content://x/1", "audio/mpeg"))
    }

    @Test fun videosAreRecognised() {
        assertTrue(MotorVideo.isVideoUri("content://media/external/video/media/7"))
        assertTrue(MotorVideo.isVideoUri("file:///sdcard/Movies/clip.MP4"))
        assertTrue(MotorVideo.isVideoUri("content://x/2", "video/mp4"))
    }

    @Test fun theEngineReadsMp4FamilyVideos() {
        val canTry = MotorVideo::motorCanTry
        assertTrue(canTry("video/mp4", "content://media/external/video/media/7"))
        assertTrue(canTry("video/quicktime", "content://x/1"))
        assertTrue(canTry(null, "file:///sdcard/DCIM/clip.MOV"))
        assertFalse(canTry("video/x-matroska", "content://x/2"))
        assertFalse(canTry("video/webm", "content://x/3"))
        assertFalse(canTry(null, "file:///sdcard/Movies/film.mkv"))
    }

    @Test fun probeAnswersAreRead() {
        val ok = MotorVideo.parse("""{"ok":true,"mime":"video/avc","width":1080,"height":1920,"rotation":90,"durationMs":15000,"hasAudio":true}""")
        assertTrue(ok.ok && ok.width == 1080 && ok.height == 1920 && ok.durationMs == 15000L && ok.hasAudio)
        val no = MotorVideo.parse("""{"ok":false,"error":"MP4 fragmentado"}""")
        assertFalse(no.ok); assertTrue(no.error == "MP4 fragmentado")
        assertFalse(MotorVideo.parse("basura").ok)
    }
}
