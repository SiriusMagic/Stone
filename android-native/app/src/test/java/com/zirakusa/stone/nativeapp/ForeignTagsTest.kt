package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.automation.actions.MetadataEdits
import com.zirakusa.stone.nativeapp.data.library.lyrics.EmbeddedLyricsReader
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTagEditor
import com.zirakusa.stone.nativeapp.data.library.tags.AudioTags
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Etiquetas de MP3, M4A, FLAC, OGG, Opus, AAC y WAV sobre archivos reales, diminutos y en silencio (los mismos de Stone Lite): se
 * escriben dentro, el audio no cambia y «Deshacer el último cambio» devuelve lo que había.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ForeignTagsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val editor = AudioTagEditor(context)
    private val jpeg by lazy { javaClass.getResourceAsStream("/tags/cover.jpg")!!.use { it.readBytes() } }

    @Before fun setUp() {
        // Robolectric dice que el disco está lleno si no se le indica otra cosa: 1 GB libre para la copia segura.
        org.robolectric.shadows.ShadowStatFs.registerStats(context.filesDir, 262_144, 262_144, 262_144)
        StoneDatabase.get(context).clearAll()
    }

    /** 40 cuadros MPEG-1 capa III de 128 kbit/s y 44,1 kHz (417 bytes cada uno), todos en silencio. */
    private fun silentMp3(): ByteArray {
        val frame = ByteArray(417).also { it[0] = 0xFF.toByte(); it[1] = 0xFB.toByte(); it[2] = 0x90.toByte(); it[3] = 0x44 }
        return ByteArray(417 * 40).also { out -> repeat(40) { frame.copyInto(out, it * 417) } }
    }

    private fun fixture(ext: String) = File(context.cacheDir, "tema.$ext").apply {
        writeBytes(if (ext == "mp3") silentMp3() else ForeignTagsTest::class.java.getResourceAsStream("/tags/silence.$ext")?.use { it.readBytes() }
            ?: File("../motor/tests/fixtures/${if (ext == "wav") "tono24.wav" else "tono.$ext"}").readBytes())
    }

    /** El sonido del archivo: en FLAC, todo lo que sigue a los bloques de datos; en MP3 y AAC, el final. */
    private fun sound(ext: String, file: File): List<Byte> {
        val bytes = file.readBytes()
        if (ext != "flac") return bytes.takeLast(200)
        var at = 4
        while (true) {
            val last = bytes[at] < 0
            at += 4 + (1..3).fold(0) { n, i -> n * 256 + (bytes[at + i].toInt() and 255) }
            if (last) return bytes.drop(at).also { assertTrue(it.isNotEmpty()) }
        }
    }

    private fun song(file: File) = Song("file://${file.absolutePath}", "tema", "", "", "", 1_000, file.length(), 1)

    @Test fun everyFieldTheCoverAndTheLyricsRoundTripWithTheAudioIntact() {
        listOf("mp3", "m4a", "flac", "ogg", "opus", "aac", "wav").forEach { ext ->
            val file = fixture(ext); val uri = song(file).uri
            val audio = sound(ext, file)
            editor.write(uri, AudioTags("Luz", "Ana", "Día", "Folk", "spa", cover = jpeg, lyrics = "Uno\nDos"))
            assertEquals(ext, AudioTags("Luz", "Ana", "Día", "Folk", "spa"), editor.read(uri))
            assertArrayEquals(ext, jpeg, editor.cover(uri))
            assertEquals(ext, "Uno\nDos", editor.lyrics(uri))
            // Solo la letra: lo demás queda como estaba.
            editor.writeLyrics(uri, "[00:01.00]Tres")
            assertEquals(ext, "Luz", editor.read(uri).title); assertArrayEquals(ext, jpeg, editor.cover(uri))
            assertEquals(ext, "[00:01.00]Tres", editor.lyrics(uri))
            // La duración la comprueba el motor en cada escritura; en WAV, OGG, Opus y M4A el final no es solo sonido.
            if (ext == "mp3" || ext == "flac" || ext == "aac") assertEquals("$ext: el audio se copia tal cual", audio, sound(ext, file))
        }
    }

    @Test fun undoFromTheScreenPutsBackWhatTheEditReplaced() {
        val file = fixture("mp3"); val song = song(file); val edits = MetadataEdits(context)
        assertNull("nada que deshacer", edits.lastEdit(song))
        edits.saveFromScreen(song, AudioTags("Primero", "Ana"))
        edits.saveFromScreen(song, AudioTags("Segundo", "Eva", cover = jpeg))
        assertArrayEquals(jpeg, editor.cover(song.uri))
        edits.undoFromScreen(edits.lastEdit(song)!!)
        assertEquals("Primero", editor.read(song.uri).title); assertEquals("Ana", editor.read(song.uri).artist)
        assertNull("antes no había portada", editor.cover(song.uri))
        assertNotNull(edits.lastEdit(song))
        edits.undoFromScreen(edits.lastEdit(song)!!)
        assertEquals("", editor.read(song.uri).title); assertNull(edits.lastEdit(song))
    }

    @Test fun aDamagedFileStaysByteForByteAndLeavesNoCopies() {
        listOf("mp3", "m4a", "flac", "ogg", "opus", "aac", "wav").forEach { ext ->
            val file = File(context.cacheDir, "roto.$ext").apply { writeBytes(ByteArray(3_000) { (it * 7).toByte() }) }
            val before = file.readBytes()
            assertTrue(ext, runCatching { editor.write(song(file).uri, AudioTags("X")) }.isFailure)
            assertArrayEquals(ext, before, file.readBytes())
        }
        assertTrue(File(context.cacheDir, "tag-edit").listFiles().orEmpty().isEmpty())
    }

    @Test fun lyricsReadByTheEngineComeWithNormalLineBreaks() {
        assertEquals("Uno\nDos\nTres", EmbeddedLyricsReader.parseForeign("""{"lyrics":"Uno\r\nDos\rTres\n"}"""))
        listOf("""{"lyrics":null}""", "{}", "", "basura").forEach { assertEquals(it, "", EmbeddedLyricsReader.parseForeign(it)) }
    }
}
