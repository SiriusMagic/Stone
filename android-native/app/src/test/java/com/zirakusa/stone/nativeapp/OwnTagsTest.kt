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
 * Stone solo edita la ficha de sus `.mmpt2` (lo hace el motor; ver `motor/src/ficha.rs`, con sus pruebas). Los MP3,
 * FLAC o M4A ya no se abren ni se tocan.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OwnTagsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun onlyMmpt2CanBeTagged() {
        val editor = AudioTagEditor(context)
        assertTrue(editor.supports("file:///sdcard/Music/canci%C3%B3n.mmpt2"))
        listOf("a.mp3", "b.flac", "c.m4a", "d.mp4", "e.mmpt5").forEach {
            assertFalse(it, editor.supports("file:///sdcard/Music/$it"))
        }
    }

    @Test fun aForeignFileIsNeverWritten() {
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
