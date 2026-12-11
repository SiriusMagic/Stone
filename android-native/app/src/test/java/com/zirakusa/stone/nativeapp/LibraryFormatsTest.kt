package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.scan.LibraryFormats
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryFormats.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** La biblioteca acepta solo `.mmpt2` (audio) y `.mmpt5` (video): ningún formato ajeno ni el `.mpt4` viejo. */
class LibraryFormatsTest {
    @Test fun keepsMmpt2AsAudioAndMmpt5AsVideoWithoutCaringAboutCase() {
        assertEquals(Kind.AUDIO, LibraryFormats.kindOf("cancion.mmpt2"))
        assertEquals(Kind.AUDIO, LibraryFormats.kindOf("Disco (2).MMPT2"))
        assertEquals(Kind.VIDEO, LibraryFormats.kindOf("clip.mmpt5"))
    }

    @Test fun dropsForeignFormatsAndTheOldMpt4() {
        listOf("a.mp3", "b.m4a", "c.aac", "d.wav", "e.flac", "f.ogg", "g.mp4", "h.mkv", "i.mov", "j.webm",
            "k.mpt4", "l.lrc", "m.txt", "sin_extension", "n.mmpt2.part").forEach {
            assertNull(it, LibraryFormats.kindOf(it))
        }
    }
}
