package com.zirakusa.stone.core

import kotlin.math.abs

/**
 * Un original (`Canción.mp3`) y su versión convertida (`Canción.mmpt2`) son la misma canción: la biblioteca enseña solo
 * la convertida. Regla prudente: ante la menor duda se ven las dos, y nunca se toca ningún archivo.
 *
 * Un original se deja de ver solo si hay una conversión del mismo tipo (audio o video) con
 * - el mismo nombre de archivo (el convertidor añade « (2)» cuando dos originales se llaman igual),
 * - la misma duración, con [TOLERANCE_MS] de margen, y ambas conocidas, y
 * - la misma carpeta, o el mismo título y artista;
 * y además hay al menos tantas conversiones como originales que las reclaman (con un solo `a.mmpt2` para `a.mp3` y
 * `a.m4a` no se sabe de cuál salió). Puro.
 */
object ConvertedTwins {
    const val TOLERANCE_MS = 1_000L
    private val numbered = Regex(" \\(\\d+\\)$")

    /** Un archivo de la biblioteca con lo que la regla necesita. [own]: `.mmpt2` o `.mmpt5`. */
    data class File(val song: Song, val name: String, val own: Boolean)

    /** Id del original que se deja de ver → id de su conversión. */
    fun of(files: List<File>): Map<String, String> {
        val byKey = HashMap<Pair<String, Boolean>, Pair<MutableList<File>, MutableList<File>>>()
        files.forEach { file ->
            if (file.name.isBlank() || '.' !in file.name || file.song.durationMs <= 0) return@forEach
            val (originals, converted) = byKey.getOrPut(key(base(file.name)) to file.song.isVideo) {
                mutableListOf<File>() to mutableListOf() }
            (if (file.own) converted else originals) += file
        }
        val twins = HashMap<String, String>()
        byKey.values.forEach { (originals, converted) ->
            if (originals.isEmpty() || converted.isEmpty()) return@forEach
            val matches = originals.associateWith { o -> converted.filter { same(o, it) } }
            matches.forEach { (original, candidates) ->
                if (candidates.isEmpty()) return@forEach
                val rivals = matches.values.count { other -> other.any(candidates::contains) }
                if (candidates.size < rivals) return@forEach
                twins[original.song.id] = candidates.minWith(compareBy(
                    { stem(it.name) != stem(original.name) }, { it.song.folder != original.song.folder }, { it.song.id })).song.id
            }
        }
        return twins
    }

    private fun same(original: File, converted: File): Boolean {
        val a = original.song; val b = converted.song
        if (abs(a.durationMs - b.durationMs) > TOLERANCE_MS) return false
        return (a.folder.isNotBlank() && a.folder == b.folder) ||
            (a.title.isNotBlank() && key(a.title) == key(b.title) && key(a.artist) == key(b.artist))
    }

    private fun stem(name: String) = name.substringBeforeLast('.')
    private fun base(name: String) = stem(name).replace(numbered, "")
    private fun key(text: String) = text.replace('_', ' ').trim().replace(Regex("\\s+"), " ").lowercase()
}
