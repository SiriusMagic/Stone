package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.data.library.FieldRules
import com.zirakusa.stone.nativeapp.data.library.FieldRules.Problem
import com.zirakusa.stone.nativeapp.ui.components.StoneLoad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FieldRulesTest {
    @Test fun el_nombre_de_playlist_es_obligatorio_pero_no_empieza_en_rojo() {
        assertNull(FieldRules.playlistName("", touched = false))
        assertEquals(Problem.BLANK, FieldRules.playlistName("", touched = true))
        assertEquals(Problem.BLANK, FieldRules.playlistName("   "))
        assertNull(FieldRules.playlistName("Para correr"))
    }

    @Test fun la_fecha_de_video_acepta_vacia_anio_mes_dia_y_hora() {
        listOf("", "  ", "2024", "2024-05", "2024-05-12", "2024-02-29", "2000-02-29", "2024-05-12T10:00:00Z").forEach {
            assertNull(it, FieldRules.videoDate(it))
        }
    }

    @Test fun la_fecha_de_video_rechaza_lo_que_no_existe_o_no_tiene_formato() {
        listOf("ayer", "24", "12/05/2024", "2024-13", "2024-00", "2024-04-31", "2023-02-29", "1900-02-29",
            "2024-5-1", "0999", "2024T10", "2024-05-12 extra").forEach {
            assertEquals(it, Problem.BAD_DATE, FieldRules.videoDate(it))
        }
    }

    @Test fun el_estado_de_una_lista_sale_de_lo_que_llego() {
        assertEquals(StoneLoad.Loading, StoneLoad.of<String>(null, failed = false))
        assertEquals(StoneLoad.Empty, StoneLoad.of(emptyList<String>(), failed = false))
        assertEquals(StoneLoad.Ready(listOf("a")), StoneLoad.of(listOf("a"), failed = false))
        assertEquals(StoneLoad.Failed(), StoneLoad.of(emptyList<String>(), failed = true))
        assertEquals(StoneLoad.Failed("sin red"), StoneLoad.of<String>(null, failed = true, reason = "sin red"))
        assertEquals(StoneLoad.Failed("sin red"), StoneLoad.of(Result.failure<List<String>>(Exception()), { "sin red" }))
        assertEquals(StoneLoad.Empty, StoneLoad.of(Result.success(emptyList<String>())))
    }
}
