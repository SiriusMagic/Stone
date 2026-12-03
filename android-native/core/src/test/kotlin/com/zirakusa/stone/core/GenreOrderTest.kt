package com.zirakusa.stone.core

import com.zirakusa.stone.core.GenreOrder.By
import kotlin.test.Test
import kotlin.test.assertEquals

class GenreOrderTest {
    private val none = "Sin género"
    private val groups = listOf("Rock" to List(5) { it }, "salsa" to List(9) { it }, none to List(20) { it },
        "Électro" to List(2) { it }, "Bachata" to List(5) { it })

    private fun names(by: By, descending: Boolean) = GenreOrder.sort(groups, by, descending, none).map { it.first }

    @Test fun byNameOrByHowManySongsWithTheUnknownLast() {
        assertEquals(listOf("Bachata", "Électro", "Rock", "salsa", none), names(By.NAME, false))
        assertEquals(listOf("salsa", "Rock", "Électro", "Bachata", none), names(By.NAME, true))
        // Most songs first; equal counts by name. The unknown group is last even with the most songs.
        assertEquals(listOf("salsa", "Bachata", "Rock", "Électro", none), names(By.COUNT, true))
        assertEquals(listOf("Électro", "Bachata", "Rock", "salsa", none), names(By.COUNT, false))
    }

    @Test fun unknownTagsAreTheSameGroup() {
        listOf("", "  ", "Desconocido", "desconocido ", "Unknown", "<unknown>", "Sin género").forEach { assertEquals(none, GenreOrder.of(it, none), it) }
        assertEquals("Rock", GenreOrder.of(" Rock ", none))
        assertEquals("Other", GenreOrder.of("Other", none))                     // a real ID3 genre
    }
}
