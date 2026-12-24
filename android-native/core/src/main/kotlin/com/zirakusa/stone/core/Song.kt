package com.zirakusa.stone.core

data class Song(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val folder: String,
    val durationMs: Long,
    val size: Long,
    val modifiedMs: Long,
    val lyrics: List<String> = emptyList(),
    val syncedLyrics: List<LyricLine> = emptyList(),
    val isVideo: Boolean = false,
    /** Optional artwork extracted from a Stone package. Normal files use embedded artwork. */
    val artworkUri: String = "",
    /** Genre tag ("Electrónica", "Rock"…); empty when the file has none. */
    val genre: String = "",
    /** Language tag as the file has it («eng», «Español»…); empty when there is none. See [Language]. */
    val language: String = "",
    /** A voice or call recording ([Recordings]): kept out of the library unless the person shows it again. */
    val recording: Boolean = false,
    /** Nombre del archivo («Canción.mp3»), o vacío si aún no se sabe. */
    val fileName: String = "",
) {
    val id: String get() = "local:$uri"
    val artworkSource: String get() = artworkUri.ifBlank { uri }
    fun matches(query: String) = listOf(title, artist, album, folder, genre).any {
        it.contains(query.trim(), ignoreCase = true)
    }
    fun canReuse(newSize: Long, newModifiedMs: Long) =
        newModifiedMs > 0 && newSize > 0 && size == newSize && modifiedMs == newModifiedMs
}
