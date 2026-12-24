package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.playback.motor.MotorVideo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** These rules say what is a video (Stone's own or one Android decodes) and read its probe. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotorVideoTest {
    @Test fun songsAreNotVideo() {
        assertFalse(MotorVideo.isVideoUri("content://media/external/audio/media/12"))
        assertFalse(MotorVideo.isVideoUri("file:///sdcard/Music/canci%C3%B3n.mmpt2"))
        assertFalse(MotorVideo.isVideoUri("content://x/1", "audio/mpeg"))
    }

    @Test fun videosAreRecognised() {
        assertTrue(MotorVideo.isVideoUri("content://media/external/video/media/7"))
        assertTrue(MotorVideo.isVideoUri("file:///sdcard/Movies/clip.MMPT5"))
        assertTrue(MotorVideo.isVideoUri("content://com.android.externalstorage.documents/document/primary%3AMovies%2Fclip.mmpt5"))
        assertTrue(MotorVideo.isVideoUri("content://x/2", "video/mp4"))
        assertTrue(MotorVideo.isVideoUri("content://com.android.externalstorage.documents/document/primary%3AMovies%2Fclip.mkv"))
    }

    @Test fun probeAnswersAreRead() {
        val ok = MotorVideo.parse("""{"ok":true,"width":1080,"height":1920,"frames":450,"durationMs":15000,"hasAudio":true}""")
        assertTrue(ok.ok && ok.width == 1080 && ok.height == 1920 && ok.durationMs == 15000L && ok.hasAudio)
        val no = MotorVideo.parse("""{"ok":false,"error":"no es un .mmpt5"}""")
        assertFalse(no.ok); assertTrue(no.error == "no es un .mmpt5")
        assertFalse(MotorVideo.parse("basura").ok)
        assertTrue(MotorVideo.parse("""{"ok":true,"own":true,"width":2,"height":2,"durationMs":1,"hasAudio":false}""").own)
        assertFalse("decoded by Android", ok.own)
        assertTrue("an MP4 with only sound", MotorVideo.parse("""{"ok":false,"noVideo":true,"error":"x"}""").noVideo)
    }
}
