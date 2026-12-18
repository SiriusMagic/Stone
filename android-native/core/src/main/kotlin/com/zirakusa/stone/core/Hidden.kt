package com.zirakusa.stone.core

/**
 * What the library shows. A song is hidden when the person chose «Ocultar» ([hidden]) or when it is a recording
 * ([Song.recording]) the person has not shown again ([shown]); «Eliminado recientemente» ([deleted]) wins over both.
 * Hiding never touches the file. Pure.
 */
object Hidden {
    data class Split(val visible: List<Song>, val hidden: List<Song>, val deleted: List<Song>)

    fun isHidden(song: Song, hidden: Set<String>, shown: Set<String>) =
        song.id in hidden || (song.recording && song.id !in shown)

    fun split(songs: List<Song>, deleted: Set<String>, hidden: Set<String>, shown: Set<String>): Split {
        val (gone, rest) = songs.partition { it.id in deleted }
        val (out, visible) = rest.partition { isHidden(it, hidden, shown) }
        return Split(visible, out, gone)
    }
}
