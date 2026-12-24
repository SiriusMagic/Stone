package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Naming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mmpt2NamingTest {
    @Test fun acepta_los_formatos_del_convertidor_sin_importar_mayusculas() {
        listOf("a.mp3", "b.M4A", "c.mp4", "d.aac", "e.flac", "f.ogg", "g.oga", "h.WAV", "i.opus", "j.mkv", "k.webm").forEach {
            assertTrue(it, Mmpt2Naming.isSource(it))
        }
    }

    @Test fun ignora_lo_que_no_es_audio_y_lo_ya_convertido() {
        listOf("foto.jpg", "nota.txt", "cancion.mmpt2", "cancion.mmpt5", "sin_extension", ".oculto").forEach {
            assertFalse(it, Mmpt2Naming.isSource(it))
        }
    }

    @Test fun el_titulo_es_el_nombre_sin_la_ultima_extension() {
        assertEquals("Canción", Mmpt2Naming.titleOf("Canción.mp3"))
        assertEquals("disco.final", Mmpt2Naming.titleOf("disco.final.flac"))
    }

    @Test fun el_titulo_de_reserva_cambia_guiones_bajos_por_espacios_sin_tocar_el_nombre_de_salida() {
        val name = "_Let_s_raise_a_glass_or_two__(MP3_320K).mp3"
        assertEquals("Let s raise a glass or two (MP3 320K)", Mmpt2Naming.displayTitleOf(name))
        assertEquals("_Let_s_raise_a_glass_or_two__(MP3_320K)", Mmpt2Naming.titleOf(name))
        assertEquals("___", Mmpt2Naming.displayTitleOf("___.mp3"))
        assertEquals("Canción", Mmpt2Naming.displayTitleOf("Canción.mp3"))
    }

    @Test fun cada_original_sale_con_su_nombre_mmpt2() {
        val jobs = Mmpt2Naming.plan(listOf("a.mp3", "b.flac"), emptySet())
        assertEquals(listOf("a.mmpt2", "b.mmpt2"), jobs.map { it.output })
        assertTrue(jobs.none { it.skip })
    }

    @Test fun dos_originales_con_el_mismo_nombre_no_se_pisan() {
        val jobs = Mmpt2Naming.plan(listOf("a.mp3", "a.m4a", "a.wav"), emptySet())
        assertEquals(listOf("a.mmpt2", "a (2).mmpt2", "a (3).mmpt2"), jobs.map { it.output })
    }

    @Test fun lo_que_ya_existe_en_destino_se_salta_y_nunca_se_sobrescribe() {
        val jobs = Mmpt2Naming.plan(listOf("a.mp3", "b.mp3"), setOf("a.mmpt2"))
        assertTrue(jobs[0].skip)
        assertFalse(jobs[1].skip)
    }

    @Test fun en_una_repeticion_cada_original_encuentra_su_salida_anterior() {
        // Primera pasada: a.mp3 → a.mmpt2, a.m4a → a (2).mmpt2. Segunda pasada con ambas ya en destino.
        val existing = setOf("a.mmpt2", "a (2).mmpt2")
        val jobs = Mmpt2Naming.plan(listOf("a.mp3", "a.m4a"), existing)
        assertTrue(jobs.all { it.skip })
        assertEquals(listOf("a.mmpt2", "a (2).mmpt2"), jobs.map { it.output })
    }

    @Test fun los_videos_salen_como_mmpt5_y_reservan_su_mmpt2_por_si_no_traen_imagen() {
        listOf("a.mp4", "b.MOV", "c.m4v", "d.3gp", "e.3g2", "f.mkv", "g.webm").forEach { assertTrue(it, Mmpt2Naming.isVideoSource(it)) }
        listOf("a.mp3", "b.m4a", "c.flac", "d.opus").forEach { assertFalse(it, Mmpt2Naming.isVideoSource(it)) }
        val jobs = Mmpt2Naming.plan(listOf("clip.mp4", "clip.mp3"), emptySet())
        assertEquals(listOf("clip.mmpt5", "clip (2).mmpt2"), jobs.map { it.output })
        assertTrue(jobs[0].video); assertFalse(jobs[1].video)
        assertEquals("clip.mmpt2", jobs[0].audioOutput)
    }

    @Test fun un_video_ya_convertido_se_salta_y_se_sabe_si_su_sonido_ya_existe() {
        val done = Mmpt2Naming.plan(listOf("clip.mp4"), setOf("clip.mmpt5")).single()
        assertTrue(done.skip)
        // Antes los MP4 salían como `.mmpt2` (solo sonido): ahora sale también su `.mmpt5`, sin borrar nada.
        val before = Mmpt2Naming.plan(listOf("clip.mp4"), setOf("clip.mmpt2")).single()
        assertFalse(before.skip); assertTrue(before.audioExists)
    }
}
