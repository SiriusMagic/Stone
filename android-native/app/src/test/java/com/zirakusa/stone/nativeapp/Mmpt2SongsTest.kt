package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import org.json.JSONObject
import com.zirakusa.stone.core.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Mmpt2SongsTest {
    @Test fun la_ficha_de_un_mmpt2_entra_en_la_biblioteca() {
        val info = Mmpt2Songs.parseInfo(JSONObject(
            """{"ok":true,"title":"Luna","artist":"Ro Mi","album":"Cielo","durationMs":215000,"sampleRate":44100,"channels":2}"""))!!
        assertEquals("Luna", info.title)
        assertEquals("Ro Mi", info.artist)
        assertEquals("Cielo", info.album)
        assertEquals(215_000L, info.durationMs)
    }

    @Test fun la_letra_el_genero_y_la_portada_llegan_a_la_biblioteca() {
        val info = Mmpt2Songs.parseInfo(JSONObject("""{"ok":true,"title":"After Dark","artist":"Mr.Kitty","album":"Time",
            "year":2014,"durationMs":250000,"tags":{"GENRE":"Synthwave","FUENTE_LEIDA":"1"},
            "lyrics":[{"ms":1000,"text":"Uno"},{"ms":2500,"text":"Dos"}],"hasCover":true,"sourceRead":true}"""))!!
        assertEquals("Synthwave", info.genre)
        assertEquals(2014, info.year)
        assertTrue(info.hasCover && info.sourceRead)
        assertEquals(listOf("Uno", "Dos"), info.plainLyrics)
        assertEquals(listOf(LyricLine(1000, "Uno"), LyricLine(2500, "Dos")), info.syncedLyrics)
    }

    @Test fun una_letra_sin_tiempos_no_se_sincroniza_y_lo_viejo_pide_completar() {
        val info = Mmpt2Songs.parseInfo(JSONObject("""{"ok":true,"title":"x","durationMs":1,
            "lyrics":[{"ms":0,"text":"Verso"},{"ms":0,"text":"Otro"}]}"""))!!
        assertEquals(listOf("Verso", "Otro"), info.plainLyrics)
        assertTrue(info.syncedLyrics.isEmpty())
        assertFalse(info.hasCover)
        assertFalse("un .mmpt2 de antes no lleva la marca: el convertidor lo completa", info.sourceRead)
        assertEquals("", info.genre)
    }

    @Test fun un_archivo_que_no_se_puede_leer_no_entra() {
        assertNull(Mmpt2Songs.parseInfo(JSONObject("""{"ok":false,"error":"no es un .mmpt2 válido"}""")))
        assertNull(Mmpt2Songs.parseInfo(JSONObject("{}")))
    }
}
