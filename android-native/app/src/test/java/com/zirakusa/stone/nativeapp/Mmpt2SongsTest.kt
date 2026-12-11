package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun un_archivo_que_no_se_puede_leer_no_entra() {
        assertNull(Mmpt2Songs.parseInfo(JSONObject("""{"ok":false,"error":"no es un .mmpt2 válido"}""")))
        assertNull(Mmpt2Songs.parseInfo(JSONObject("{}")))
    }
}
