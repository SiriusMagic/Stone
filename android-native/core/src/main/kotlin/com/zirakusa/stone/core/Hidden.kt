package com.zirakusa.stone.core

/**
 * What the library shows. A song is hidden when the person chose «Ocultar» ([hidden]) or when it is a recording
 * ([Song.recording]) or a short/small song ([ScanFilter]) the person has not shown again ([shown]); «Eliminado recientemente» ([deleted]) wins over both.
 * Hiding never touches the file. Pure.
 */
object Hidden {
    data class Split(val visible: List<Song>, val hidden: List<Song>, val deleted: List<Song>)

    fun isHidden(song: Song, hidden: Set<String>, shown: Set<String>, filter: ScanFilter = ScanFilter.OFF) =
        song.id in hidden || ((song.recording || filter.tooSmall(song)) && song.id !in shown)

    /** Hidden on Stone's own (a recording, or too short/small for [filter]), so «Mostrar» must remember the choice. */
    fun automatic(song: Song, filter: ScanFilter) = song.recording || filter.tooSmall(song)

    fun split(songs: List<Song>, deleted: Set<String>, hidden: Set<String>, shown: Set<String>,
        filter: ScanFilter = ScanFilter.OFF): Split {
        val (gone, rest) = songs.partition { it.id in deleted }
        val (out, visible) = rest.partition { isHidden(it, hidden, shown, filter) }
        return Split(visible, out, gone)
    }
}
