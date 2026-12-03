package com.zirakusa.stone.core

import java.text.Normalizer
import java.util.Locale

/**
 * The «Géneros» grid: which genre a song is in and the order of the cards. A blank genre and the tags that only say «no
 * se sabe» («Desconocido», «Unknown», «<unknown>») are one group, always last whatever the order: it is not a genre.
 * Pure.
 */
object GenreOrder {
    enum class By { NAME, COUNT }

    private val unknown = setOf("desconocido", "desconocida", "unknown", "<unknown>", "unknown genre", "sin genero", "none", "n/a", "-", "?")

    private fun plain(text: String) = Normalizer.normalize(text.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")

    /** The genre a song is shown in: its own, or [none] when it has none worth showing. */
    fun of(raw: String, none: String): String = raw.trim().takeUnless { it.isEmpty() || plain(it) in unknown } ?: none

    /**
     * [groups] (genre, songs) in order: by name (A–Z, or Z–A when [descending]) or by how many songs (most first when
     * [descending]); equal counts go by name. [none] stays at the end either way.
     */
    fun <T> sort(groups: List<Pair<String, List<T>>>, by: By, descending: Boolean, none: String): List<Pair<String, List<T>>> {
        val (missing, named) = groups.partition { it.first == none }
        val byName = compareBy<Pair<String, List<T>>> { plain(it.first) }
        val order = when (by) {
            By.NAME -> if (descending) byName.reversed() else byName
            By.COUNT -> (if (descending) compareByDescending<Pair<String, List<T>>> { it.second.size } else compareBy { it.second.size })
                .then(byName)
        }
        return named.sortedWith(order) + missing
    }
}
