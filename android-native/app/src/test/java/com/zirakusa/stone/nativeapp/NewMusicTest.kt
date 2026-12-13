package com.zirakusa.stone.nativeapp

import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.zirakusa.stone.nativeapp.automation.gosbi.GosbiContract
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.data.library.convert.ConvertService
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Converter
import com.zirakusa.stone.nativeapp.data.library.convert.NewMusicRules
import kotlinx.coroutines.flow.first
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NewMusicTest {
    @Test fun solo_se_anuncia_lo_que_no_se_anuncio_antes() {
        val pending = listOf("a.mp3", "Rock/b.m4a", "c.mp4")
        assertEquals(pending, NewMusicRules.toAnnounce(pending, emptySet()))
        assertEquals(listOf("c.mp4"), NewMusicRules.toAnnounce(pending, setOf("a.mp3", "Rock/b.m4a")))
        assertTrue(NewMusicRules.toAnnounce(pending, pending.toSet()).isEmpty())
    }

    @Test fun lo_convertido_se_olvida_y_si_vuelve_se_anuncia_otra_vez() {
        // «a.mp3» ya se convirtió: deja de estar pendiente y sale de lo anunciado.
        val announced = NewMusicRules.remember(listOf("Rock/b.m4a"))
        assertEquals(setOf("Rock/b.m4a"), announced)
        assertEquals(listOf("a.mp3"), NewMusicRules.toAnnounce(listOf("a.mp3", "Rock/b.m4a"), announced))
    }

    @Test fun la_clave_es_la_ruta_dentro_del_origen_y_la_etiqueta_el_titulo() {
        assertEquals("Rock/Viejo/x.mp3", NewMusicRules.key(listOf("Rock", "Viejo"), "x.mp3"))
        assertEquals("x.mp3", NewMusicRules.key(emptyList(), "x.mp3"))
        assertEquals("Let s raise (MP3 320K)", NewMusicRules.label("Rock/_Let_s_raise__(MP3_320K).mp3"))
    }

    /** La copia para Arka en Descargas/model es opcional: si Android no deja escribirla, el escaneo no falla entero. */
    @Test fun el_escaneo_sigue_si_no_se_puede_escribir_la_copia_para_arka() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Un directorio donde va el `.part` hace que escribir la copia falle, como un archivo ajeno en el teléfono.
        assertTrue(java.io.File(GosbiContract.dir(), "library.json.part").mkdirs())
        val tree = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
        context.getSharedPreferences("stone-native-library", Context.MODE_PRIVATE).edit {
            putStringSet("folders", setOf(tree))
        }
        val result = LibraryRepository(context).refresh(manual = true)
        assertNotNull(result)
        // La carpeta sin permiso se avisa sola; el resto de la biblioteca se actualiza.
        assertEquals(listOf(tree), result!!.unreadable)
    }

    /** Sin servicio en primer plano, Android congela Stone al salir y la conversión se queda parada. */
    @Test fun cada_conversion_pide_su_servicio_en_primer_plano() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        assertTrue(Mmpt2Converter.start(app, "content://x/tree/origen".toUri(), "content://x/tree/destino".toUri()))
        val started = org.robolectric.Shadows.shadowOf(app).nextStartedService
        assertEquals(ConvertService::class.java.name, started.component?.className)
        runBlocking { Mmpt2Converter.state.first { !it.running } }
    }
}
