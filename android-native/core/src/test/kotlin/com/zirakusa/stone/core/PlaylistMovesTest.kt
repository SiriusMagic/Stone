package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistMovesTest {
    private val ids = listOf("a", "b", "c", "d")

    @Test fun movesOneSong() {
        assertEquals(listOf("b", "c", "a", "d"), PlaylistMoves.move(ids, 0, 2))
        assertEquals(listOf("d", "a", "b", "c"), PlaylistMoves.move(ids, 3, 0))
        assertEquals(ids, PlaylistMoves.move(ids, 0, 9))
        assertEquals(ids, PlaylistMoves.move(ids, 2, 2))
    }

    @Test fun aPartialOrderNeverDropsSongs() {
        assertEquals(listOf("c", "a", "b", "d"), PlaylistMoves.reorder(ids, listOf("c", "a", "zz", "c")))
        assertEquals(ids, PlaylistMoves.reorder(ids, emptyList()))
    }
}
