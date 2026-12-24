package com.zirakusa.stone.nativeapp.automation.actions

import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.user.StonePlaylist
import com.zirakusa.stone.nativeapp.playback.control.AudioMode
import com.zirakusa.stone.nativeapp.playback.control.PlaybackState

/**
 * What the running app offers to automation. Implemented by the UI with its existing view
 * models, so agents use exactly the same code paths as the buttons on screen.
 */
interface AutomationHost {
    val playback: PlaybackState
    val songs: List<Song>
    val playlists: List<StonePlaylist>
    val theme: String
    val language: String

    fun progress(): Pair<Long, Long>
    fun toggle()
    fun next()
    fun previous()
    fun seek(positionMs: Long)
    fun setSpeed(speed: Float)
    fun setVolume(percent: Int)
    fun play(song: Song, queue: List<Song>)
    fun playNext(songs: List<Song>)
    fun setAudioMode(mode: AudioMode)
    fun createPlaylist(name: String)
    fun addToPlaylist(playlistId: String, song: Song)
    fun setTheme(key: String)
    fun setLanguage(code: String)
    fun refreshLibrary()
    /** Sleep timer: [minutes] 0 turns it off. */
    fun setSleepTimer(minutes: Int, finishTrack: Boolean, fadeOut: Boolean)
    fun extendSleepTimer(minutes: Int)
    fun setLauncherIcon(key: String)

    // Added in 1.6.7. Defaults keep older hosts (tests) compiling.
    val favoriteIds: Set<String> get() = emptySet()
    /** Sort key (LibrarySort name in lowercase) and whether it is descending. */
    val librarySort: Pair<String, Boolean> get() = "title" to false
    val videoScale: String get() = "auto"
    fun setShuffle(enabled: Boolean) {}
    /** 0 off, 1 one, 2 all (StonePlayer repeat modes). */
    fun setRepeat(mode: Int) {}
    fun playQueueIndex(index: Int) {}
    fun moveQueue(from: Int, to: Int) {}
    fun removeFromQueue(index: Int) {}
    fun clearQueue() {}
    fun toggleFavorite() {}
    fun setEqualizerEnabled(enabled: Boolean) {}
    fun setEqualizerBand(index: Int, value: Int) {}
    fun setEqualizerPreset(name: String, values: List<Int>) {}
    fun setEqualizerByGenre(enabled: Boolean) {}
    fun removeFromPlaylist(playlistId: String, song: Song) {}
    fun sortLibrary(key: String, descending: Boolean) {}
    fun setVideoScale(key: String) {}
    /** Window brightness 2-100, or null to follow the system again. False when no screen is available. */
    fun setScreenBrightness(percent: Int?): Boolean = false
    /** portrait, landscape or auto. */
    fun setOrientation(key: String): Boolean = false

    // Added in 1.6.8.
    fun setFavorite(songId: String, favorite: Boolean) {}
    fun renamePlaylist(playlistId: String, name: String) {}
    fun deletePlaylist(playlistId: String) {}
    fun setHardwareAcceleration(key: String) {}
    fun setPlayWithOthers(enabled: Boolean) {}

    // Added in 1.8.38: Ajustes › Archivos ocultos.
    /** Voice/call recordings Stone hid on its own and items hidden with «Ocultar». */
    val hiddenSongs: List<Song> get() = emptyList()
    fun hide(song: Song) {}
    fun showHidden(song: Song) {}

    // Added in 1.9.0.
    /** Ajustes › Escanear › «Ocultar audios cortos o pequeños»: minimum seconds and KB (0 = off). */
    val scanFilter: Pair<Int, Int> get() = 0 to 0
    fun setScanFilter(seconds: Int, kb: Int) {}
    /** A new playlist with [songIds] in that order; returns its id. */
    fun createPlaylistWith(name: String, songIds: List<String>): String? = null
    /** Manual order of a playlist; ids it leaves out keep their place after the ones given. */
    fun reorderPlaylist(playlistId: String, songIds: List<String>) {}
    /** Opens Android's «save as» (export) or «open» (restore) dialog for a local copy. False with no screen. */
    fun openBackupDialog(restore: Boolean): Boolean = false
    /** «Traer de Stone Lite»: opens Android's file dialog; Stone shows what it would add and asks. False with no screen. */
    fun openLiteImport(): Boolean = false
    /** Originals (MP3, MP4…) not listed because their converted `.mmpt2`/`.mmpt5` is in the library. */
    val convertedOriginals: Int get() = 0
    /** What a copy made now would hold (counts), or null when unknown. */
    fun backupSummary(): org.json.JSONObject? = null
}
