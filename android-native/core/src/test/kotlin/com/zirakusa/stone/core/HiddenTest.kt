package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenTest {
    private fun song(n: String, recording: Boolean = false) = Song("content://x/$n", n, "", "", "", 1, 1, 1, recording = recording)

    @Test fun recordingsAndChosenSongsAreHiddenUntilShown() {
        val music = song("music"); val chosen = song("chosen"); val voice = song("voice", recording = true)
        val shownAgain = song("call", recording = true); val trash = song("trash", recording = true)
        val split = Hidden.split(listOf(music, chosen, voice, shownAgain, trash), deleted = setOf(trash.id),
            hidden = setOf(chosen.id), shown = setOf(shownAgain.id))
        assertEquals(listOf(music, shownAgain), split.visible)
        assertEquals(listOf(chosen, voice), split.hidden)
        assertEquals(listOf(trash), split.deleted)       // «Eliminado recientemente» wins
    }
}
