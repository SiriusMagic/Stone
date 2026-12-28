package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.library.lyrics.EmbeddedLyricsReader
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTagEditor
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * La ficha de un `.mmpt2` la edita el motor (`motor/src/ficha.rs`, con sus pruebas); la de MP3, M4A, FLAC y OGG,
 * `ForeignTags` (ver `ForeignTagsTest`). Lo demás no se escribe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OwnTagsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun onlyFormatsThatCanBeRewrittenSafelyAreTagged() {
        val editor = AudioTagEditor(context)
        assertTrue(editor.supports("file:///sdcard/Music/canci%C3%B3n.mmpt2"))
        listOf("a.mp3", "b.flac", "c.m4a", "d.ogg", "e.opus", "f.aac", "g.WAV").forEach { assertTrue(it, editor.supports("file:///sdcard/Music/$it")) }
        listOf("d.mp4", "e.mkv", "f.mmpt5", "g.webm").forEach {
            assertFalse(it, editor.supports("file:///sdcard/Music/$it"))
        }
    }

    @Test fun aDamagedForeignFileIsNeverWritten() {
        val file = File(context.cacheDir, "stone-${System.nanoTime()}.mp3")
        val bytes = "ID3\u0004\u0000\u0000\u0000\u0000\u0000\u0000audio".toByteArray(Charsets.ISO_8859_1)
        file.writeBytes(bytes)
        val result = runCatching { AudioTagEditor(context).write(file.toURI().toString(), AudioTags(title = "X")) }
        assertTrue(result.isFailure)
        assertTrue(file.readBytes().contentEquals(bytes))
    }

    @Test fun storedLyricsComeBackAsLrcOrPlainText() {
        assertEquals("[00:01.00]Hola\n[01:02.50]Adiós", EmbeddedLyricsReader.lrc(listOf(1000L to "Hola", 62_500L to "Adiós")))
        assertEquals("Uno\nDos", EmbeddedLyricsReader.lrc(listOf(0L to "Uno", 0L to "Dos")))
        assertEquals("", EmbeddedLyricsReader.lrc(emptyList()))
    }
}
