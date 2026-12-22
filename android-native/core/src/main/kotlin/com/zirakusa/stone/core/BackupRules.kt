package com.zirakusa.stone.core

/**
 * What a local copy (Ajustes › Copia de seguridad, `backup_*` tools) carries: settings, playlists, favourites, play
 * counts and recent songs, lyrics typed in Stone, hidden files and the equalizer. Never the media files, the library
 * index, the trash, the edit journal, or anything that points to a file or a folder grant of this install (folder
 * URIs, private images): those would not work on another install. The copy is a file the person picks; nothing goes
 * to the internet. Pure.
 */
object BackupRules {
    const val FORMAT = "stone-backup"
    const val VERSION = 1

    enum class Part { SETTINGS, PLAYLISTS, FAVORITES, STATS, LYRICS, HIDDEN, EQUALIZER }

    private val excludedSettings = setOf("setting.convertSource", "setting.convertDestination", "setting.onboardingDone",
        "setting.mediaPermissionAsked", "setting.video.lastPreviewId")

    /** Which part [key] belongs to, or null when it never goes in a copy. */
    fun part(key: String): Part? = when {
        key in excludedSettings -> null
        key.startsWith("setting.") -> Part.SETTINGS
        key == "library.playlists" -> Part.PLAYLISTS
        key == "favorites" -> Part.FAVORITES
        key == "library.recent" || key.startsWith("library.count:") -> Part.STATS
        key == "lyrics" || key == "lyrics-offsets" -> Part.LYRICS
        key == "disposition.hidden" || key == "disposition.shown" -> Part.HIDDEN
        key.startsWith("tool.") -> Part.EQUALIZER
        else -> null
    }

    /** A value that names a file, a folder grant or an app-private path is left out (it would break elsewhere). */
    fun pointsToFile(value: String): Boolean {
        val v = value.trim()
        return v.startsWith("content://") || v.startsWith("file:") || v.startsWith("/")
    }

    fun include(key: String, value: String): Boolean = part(key) != null && !pointsToFile(value)
}
