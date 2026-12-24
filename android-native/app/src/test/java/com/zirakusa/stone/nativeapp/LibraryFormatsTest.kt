package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.scan.LibraryFormats
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryFormats.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La biblioteca acepta los formatos propios (`.mmpt2`, `.mmpt5`) y los que decodifica Android; nada más. */
class LibraryFormatsTest {
    @Test fun keepsMmpt2AsAudioAndMmpt5AsVideoWithoutCaringAboutCase() {
        assertEquals(Kind.AUDIO, LibraryFormats.kindOf("cancion.mmpt2"))
        assertEquals(Kind.AUDIO, LibraryFormats.kindOf("Disco (2).MMPT2"))
        assertEquals(Kind.VIDEO, LibraryFormats.kindOf("clip.mmpt5"))
    }

    @Test fun acceptsEverydayMusicAndVideoFiles() {
        listOf("a.mp3", "b.M4A", "c.aac", "d.wav", "e.flac", "f.ogg", "g.oga", "h.opus").forEach {
            assertEquals(it, Kind.AUDIO, LibraryFormats.kindOf(it)); assertFalse(it, LibraryFormats.isOwn(it))
        }
        listOf("a.mp4", "b.m4v", "c.MKV", "d.webm", "e.mov", "f.3gp").forEach {
            assertEquals(it, Kind.VIDEO, LibraryFormats.kindOf(it)); assertFalse(it, LibraryFormats.isOwn(it))
        }
        assertTrue(LibraryFormats.isOwn("a.MMPT2") && LibraryFormats.isOwn("b.mmpt5"))
    }

    @Test fun dropsTheOldMpt4AndWhatIsNotMusic() {
        listOf("k.mpt4", "l.lrc", "m.txt", "sin_extension", "n.mmpt2.part", "o.mp3.tmp", "foto.jpg").forEach {
            assertNull(it, LibraryFormats.kindOf(it))
        }
    }

    @Test fun savedAddressesAreReadByTheirFileName() {
        val tree = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F"
        assertTrue(LibraryFormats.acceptsUri(tree + "Mi%20canci%C3%B3n%2B1.mmpt2"))
        assertTrue(LibraryFormats.acceptsUri(tree + "clip.MMPT5"))
        assertTrue(LibraryFormats.acceptsUri(tree + "_Let_s_raise_a_glass_or_two__(MP3_320K).mp3"))
        assertTrue(LibraryFormats.acceptsUri("file:///data/user/0/x/files/imported-media/a.m4a"))
        assertFalse(LibraryFormats.acceptsUri(tree + "viejo.mpt4"))
        assertFalse("MediaStore addresses do not say the format", LibraryFormats.acceptsUri("content://media/external/audio/media/42"))
        assertEquals("Mi canción+1.mmpt2", LibraryFormats.nameOfUri(tree + "Mi%20canci%C3%B3n%2B1.mmpt2"))
        assertEquals("a.mp3", LibraryFormats.nameOfUri("content://x/document/primary%3Aa.mp3"))
    }
}
