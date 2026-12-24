package com.zirakusa.stone.nativeapp.feature.library

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.notifications.NewFilesNotifier
import com.zirakusa.stone.nativeapp.data.library.notifications.NewMusicOffer
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import com.zirakusa.stone.nativeapp.data.library.user.LibraryUserStore
import com.zirakusa.stone.nativeapp.data.library.user.PlaylistCoverStore
import com.zirakusa.stone.nativeapp.data.library.user.StonePlaylist
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LibraryState(val songs: List<Song> = emptyList(), val scanning: Boolean = false,
    /** Revisando la carpeta del convertidor (las `.mmpt2`): la barra de carga también se ve mientras tanto. */
    val loadingMotor: Boolean = false,
    /** Leyendo el índice guardado al abrir Stone: la lista muestra su silueta en vez de «No hay canciones». */
    val loading: Boolean = false,
    val hasFolder: Boolean = false, val failed: Boolean = false,
    val playlists: List<StonePlaylist> = emptyList(), val favoriteIds: Set<String> = emptySet(),
    val recentIds: List<String> = emptyList(), val playCounts: Map<String, Int> = emptyMap(),
    val deletedSongs: List<Song> = emptyList(),
    /** Ajustes › Archivos ocultos: «Ocultar» and the recordings Stone hides on its own. */
    val hiddenSongs: List<Song> = emptyList(),
    val playlistCovers: Map<String, String> = emptyMap(),
    val unreadableFolders: List<String> = emptyList(),
    /** Originales que no se ven porque se ve su conversión (ver `ConvertedTwins`). */
    val convertedOriginals: Int = 0)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private data class UserSnapshot(val playlists: List<StonePlaylist>, val favorites: Set<String>,
        val recent: List<String>, val counts: Map<String, Int>,
        val playlistCovers: Map<String, String>)
    private val repository = LibraryRepository(application)
    private val userStore = LibraryUserStore(application)
    private val playlistCoverStore = PlaylistCoverStore(application)
    private val settings = StoneSettingsStore(application)
    private val mutable = MutableStateFlow(LibraryState(hasFolder = repository.hasSource, loading = true))
    val state = mutable.asStateFlow()
    private var active = false
    /** Ya se escaneó en este arranque de la app (para «Escanear solo una vez»). */
    private companion object { var scannedThisLaunch = false }
    private var scanJob: Job? = null
    /** Lee el índice guardado (sin escanear). Se repite al volver a Stone si la lista se había liberado. */
    private fun loadCached(): Job = viewModelScope.launch {
        val cached = repository.cached()
        val songs = cached.songs
        val user = readUserSnapshot(songs)
        mutable.update { it.copy(songs = songs, playlists = user.playlists,
            favoriteIds = user.favorites, recentIds = user.recent,
            playCounts = user.counts,
            deletedSongs = cached.deletedSongs, hiddenSongs = cached.hiddenSongs, playlistCovers = user.playlistCovers, loading = false,
            convertedOriginals = cached.convertedOriginals) }
    }
    private var loadJob: Job = loadCached()
    private var released = false

    private var lyricsJob: Job? = null
    private var motorJob: Job? = null

    /**
     * Revisa la carpeta del convertidor aparte del escaneo completo: no se corta al salir de Stone y cada pocas
     * canciones nuevas las muestra (y las deja guardadas), así nunca hay que esperar a que termine todo.
     */
    private fun refreshMotor() {
        if (motorJob?.isActive == true) return
        motorJob = viewModelScope.launch {
            loadJob.join()
            mutable.update { it.copy(loadingMotor = true) }
            val changed = try {
                runCatching { repository.refreshMotor { viewModelScope.launch { showSaved() } } }.getOrDefault(false)
            } finally { mutable.update { it.copy(loadingMotor = false) } }
            if (changed) { showSaved(); indexLyrics() }
        }
    }

    /** Lo guardado y los datos de la persona (listas, favoritas, conteos) otra vez: tras el filtro o una copia restaurada. */
    private suspend fun reloadAll() {
        if (released) return
        val cached = repository.cached()
        val user = readUserSnapshot(cached.songs)
        mutable.update { it.copy(songs = cached.songs, deletedSongs = cached.deletedSongs, hiddenSongs = cached.hiddenSongs,
            playlists = user.playlists, favoriteIds = user.favorites, recentIds = user.recent, playCounts = user.counts,
            playlistCovers = user.playlistCovers, convertedOriginals = cached.convertedOriginals) }
    }

    /** Vuelve a pintar lo guardado (rápido: no recorre carpetas). */
    private suspend fun showSaved() {
        val saved = repository.cached()
        // Una canción recién convertida hereda favorita, listas y contador de su original.
        val user = readUserSnapshot(saved.songs)
        mutable.update { it.copy(songs = saved.songs, deletedSongs = saved.deletedSongs, hiddenSongs = saved.hiddenSongs,
            playlists = user.playlists, favoriteIds = user.favorites, playCounts = user.counts,
            convertedOriginals = saved.convertedOriginals) }
    }

    /** Refreshes which songs have lyrics (background, cached per file). */
    private fun indexLyrics() {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            runCatching { com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsIndex.scanEmbedded(getApplication(), mutable.value.songs) }
        }
    }

    init {
        com.zirakusa.stone.nativeapp.data.library.lyrics.LyricsIndex.ensureLoaded(getApplication())
        runCatching { com.zirakusa.stone.nativeapp.data.library.notifications.NotificationScheduler.schedule(getApplication()) }
        viewModelScope.launch { loadJob.join(); indexLyrics() }
        refreshMotor()
        viewModelScope.launch {
            com.zirakusa.stone.nativeapp.data.library.scan.DeviceMediaAccess.reloadRequests.collect { reloadAll() }
        }
        viewModelScope.launch {
            com.zirakusa.stone.nativeapp.data.library.scan.DeviceMediaAccess.rescanRequests.collect {
                mutable.update { it.copy(hasFolder = repository.hasSource) }
                refreshMotor()
                if (active) refresh(true)
            }
        }
    }

    fun onForeground() {
        active = true
        if (released) { released = false; loadJob = loadCached() }
        val s = settings.read()
        // «Escanear solo una vez»: al arrancar la app se escanea; las veces siguientes, no.
        val upgrade = !scannedThisLaunch && repository.outdated()
        if (upgrade || (s.autoRescan && !(s.scanOnceOnLaunch && scannedThisLaunch))) { scannedThisLaunch = true; refresh(false) }
    }

    /**
     * Fuera de Stone solo debe quedar la reproducción (el servicio y la notificación). Por eso la lista de canciones,
     * con sus letras, se libera aquí y se vuelve a leer del índice guardado al abrir Stone.
     */
    fun onBackground() {
        active = false
        scanJob?.cancel()
        if (!released && mutable.value.songs.isNotEmpty()) {
            released = true
            mutable.update { it.copy(songs = emptyList(), loading = true) }
        }
    }

    fun selectFolder(uri: Uri) {
        try {
            val resolver = getApplication<Application>().contentResolver
            runCatching { resolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                .getOrElse { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        } catch (_: SecurityException) { mutable.update { it.copy(failed = true) }; return }
        val previous = scanJob
        previous?.cancel()
        scanJob = viewModelScope.launch {
            previous?.join()
            loadJob.join()
            repository.selectFolder(uri, mutable.value.unreadableFolders)
            mutable.update { it.copy(hasFolder = true, failed = false, unreadableFolders = emptyList()) }
            if (active) scan(true)
        }
    }

    fun refresh(manual: Boolean = true) {
        if (!active || scanJob?.isActive == true) return
        val previous = scanJob
        scanJob = viewModelScope.launch { previous?.join(); loadJob.join(); scan(manual) }
        if (manual) refreshMotor()
    }

    fun delete(song: Song) {
        repository.delete(song)
        mutable.update { it.copy(songs = it.songs.filterNot { item -> item.id == song.id },
            deletedSongs = listOf(song) + it.deletedSongs) }
    }

    /** «Ocultar»: out of the library (the file stays); it can be shown again from Ajustes › Archivos ocultos. */
    fun hide(song: Song) {
        repository.hide(song)
        mutable.update { it.copy(songs = it.songs.filterNot { item -> item.id == song.id },
            hiddenSongs = (listOf(song) + it.hiddenSongs).distinctBy { item -> item.id }) }
    }

    fun show(song: Song) {
        repository.show(song)
        mutable.update { it.copy(songs = (it.songs + song).distinctBy { item -> item.id }.sortedBy { item -> item.title.lowercase() },
            hiddenSongs = it.hiddenSongs.filterNot { item -> item.id == song.id }) }
    }

    fun restoreDeleted(song: Song) { repository.restoreDeleted(song); mutable.update {
        it.copy(songs = (it.songs + song).distinctBy { item -> item.id }, deletedSongs = it.deletedSongs - song) } }
    /** Called after Android's own delete confirmation removed MediaStore files. */
    fun markPurged(songs: List<Song>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { songs.forEach(repository::markPurged) }
            val ids = songs.mapTo(mutableSetOf()) { it.id }
            mutable.update { it.copy(deletedSongs = it.deletedSongs.filterNot { song -> song.id in ids }) }
        }
    }

    /** Deletes files for good; [done] receives the songs that could not be removed. */
    fun deletePermanently(songs: List<Song>, done: (List<Song>) -> Unit = {}) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) {
                songs.filter { song -> runCatching { repository.deletePermanently(song) }.getOrDefault(false) }
            }
            val ids = removed.mapTo(mutableSetOf()) { it.id }
            mutable.update { it.copy(deletedSongs = it.deletedSongs.filterNot { song -> song.id in ids }) }
            done(songs.filterNot { it.id in ids })
        }
    }
    fun recordPlay(song: Song) { userStore.recordPlay(song.id); mutable.update { it.copy(
        recentIds = userStore.recentIds(), playCounts = it.playCounts + (song.id to userStore.playCount(song.id))) } }
    fun syncFavorites() { mutable.update { it.copy(favoriteIds = userStore.favoriteIds()) } }
    fun createPlaylist(name: String) { if (name.isNotBlank()) { userStore.createPlaylist(name)
        mutable.update { it.copy(playlists = userStore.playlists()) } } }
    /** Creates a playlist and returns its id (null when the name is blank). */
    fun newPlaylist(name: String): String? = name.takeIf { it.isNotBlank() }?.let { userStore.createPlaylist(it).id }
        ?.also { mutable.update { state -> state.copy(playlists = userStore.playlists()) } }
    /** «Guardar la cola como lista»: a new playlist with [songIds] in order; returns its id. */
    fun newPlaylistWith(name: String, songIds: List<String>): String? = name.takeIf { it.isNotBlank() }
        ?.let { userStore.createPlaylist(it, songIds).id }
        ?.also { mutable.update { state -> state.copy(playlists = userStore.playlists()) } }
    fun movePlaylistSong(playlistId: String, from: Int, to: Int) { userStore.move(playlistId, from, to)
        mutable.update { it.copy(playlists = userStore.playlists()) } }
    fun reorderPlaylist(playlistId: String, songIds: List<String>) { userStore.reorder(playlistId, songIds)
        mutable.update { it.copy(playlists = userStore.playlists()) } }
    fun addSongsToPlaylist(playlistId: String, songs: List<Song>) { songs.forEach { userStore.add(playlistId, it.id) }
        mutable.update { it.copy(playlists = userStore.playlists()) } }
    fun addToPlaylist(playlistId: String, song: Song) { userStore.add(playlistId, song.id)
        mutable.update { it.copy(playlists = userStore.playlists()) } }
    fun removeFromPlaylist(playlistId: String, song: Song) { userStore.remove(playlistId, song.id)
        mutable.update { it.copy(playlists = userStore.playlists()) } }
    fun renamePlaylist(playlistId: String, name: String) { if (name.isNotBlank()) { userStore.rename(playlistId, name)
        mutable.update { it.copy(playlists = userStore.playlists()) } } }
    fun deletePlaylist(playlistId: String) { userStore.delete(playlistId)
        mutable.update { it.copy(playlists = userStore.playlists()) } }

    fun setPlaylistCoverFromUri(playlistId: String, source: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val copied = playlistCoverStore.copyFrom(getApplication(), playlistId, source)
                userStore.setPlaylistCover(playlistId, copied)
                mutable.update { it.copy(playlistCovers = it.playlistCovers + (playlistId to copied)) }
            }
        }
    }

    fun restorePlaylistCover(playlistId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            playlistCoverStore.clear(playlistId)
            userStore.setPlaylistCover(playlistId, null)
            mutable.update { it.copy(playlistCovers = it.playlistCovers - playlistId) }
        }
    }

    private suspend fun readUserSnapshot(songs: List<Song>): UserSnapshot = withContext(Dispatchers.IO) {
        UserSnapshot(userStore.playlists(), userStore.favoriteIds(), userStore.recentIds(),
            userStore.playCounts(songs), userStore.playlistCovers())
    }

    private suspend fun scan(manual: Boolean) {
        mutable.update { it.copy(scanning = true, failed = false) }
        try {
            val known = mutable.value.songs.mapTo(HashSet()) { it.id }
            // Recién actualizado desde Stone 1.x, los MP3 de siempre aparecen por primera vez: no son «música nueva».
            val upgrade = repository.outdated()
            repository.refresh(manual)?.let { refreshed ->
                val songs = refreshed.songs
                // Only after a first index exists, so a fresh install does not announce the whole library.
                if (known.isNotEmpty() && !upgrade && settings.read().notifyNewFiles)
                    runCatching { NewFilesNotifier.notify(getApplication(), songs.filter { it.id !in known }) }
                val user = readUserSnapshot(songs)
                mutable.update { it.copy(songs = songs, deletedSongs = refreshed.deletedSongs, hiddenSongs = refreshed.hiddenSongs,
                    playlists = user.playlists, favoriteIds = user.favorites, playCounts = user.counts, unreadableFolders = refreshed.unreadable,
                    convertedOriginals = refreshed.convertedOriginals) }
                indexLyrics()
                // «Música nueva»: originales sin convertir en la carpeta de origen del convertidor.
                viewModelScope.launch(Dispatchers.IO) { runCatching { NewMusicOffer.check(getApplication()) } }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { mutable.update { it.copy(failed = true) } }
        finally { mutable.update { it.copy(scanning = false) } }
    }
}
