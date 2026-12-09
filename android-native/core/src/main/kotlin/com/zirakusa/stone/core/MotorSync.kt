package com.zirakusa.stone.core

/** Cuándo hace falta volver a pasar la biblioteca por el motor. */
object MotorSync {
    /** Huella de la música (sin videos): cambia si se añade, quita o modifica una canción. Vacía si no hay música. */
    fun signature(songs: List<Song>): String {
        val audio = songs.filter { !it.isVideo }.sortedBy { it.uri }
        if (audio.isEmpty()) return ""
        var hash = 1125899906842597L
        audio.forEach { song -> "${song.uri}|${song.size}|${song.modifiedMs}".forEach { hash = 31 * hash + it.code } }
        return "${audio.size}-${java.lang.Long.toHexString(hash)}"
    }

    /** Convertir al abrir: con carpeta elegida, con música y si la huella cambió desde la última vez completa. */
    fun shouldConvert(folder: String, songs: List<Song>, lastSignature: String): Boolean {
        val now = signature(songs)
        return folder.isNotEmpty() && now.isNotEmpty() && now != lastSignature
    }
}
