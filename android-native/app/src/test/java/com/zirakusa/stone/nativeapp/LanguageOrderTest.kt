package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.feature.library.languageOrder
import java.text.Collator
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** «Ordenar por: Idioma» sorts by the LANGUAGE tag of each `.mmpt2`. */
class LanguageOrderTest {
    private fun song(title: String, language: String) = Song("local:$title", title, "", "", "", 0, 0, 0, language = language)
    private val collator = Collator.getInstance(Locale("es"))

    @Test fun ascendingPutsNoTagFirstThenTheMostSongsThenUnknown() {
        val songs = listOf(song("E", "xx"), song("D", "spa"), song("C", "English"), song("B", ""), song("A", "eng"))
        assertEquals(listOf("B", "A", "C", "D", "E"), languageOrder(songs, collator).map { it.title })   // none · English ×2 · Spanish · unknown
    }

    @Test fun sameLanguageKeepsTitleOrderWhateverTheSpelling() {
        val songs = listOf(song("Z", "spa"), song("M", "Español"), song("A", "es"))
        assertEquals(listOf("A", "M", "Z"), languageOrder(songs, collator).map { it.title })
    }
}
