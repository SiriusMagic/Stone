package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.edit
import androidx.core.net.toUri
import com.zirakusa.stone.core.ConvertedTwins
import com.zirakusa.stone.core.Hidden
import com.zirakusa.stone.core.RefreshPolicy
import com.zirakusa.stone.core.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.zirakusa.stone.nativeapp.data.library.tags.VideoMetadataStore
import com.zirakusa.stone.nativeapp.data.library.user.SongDispositionStore
import com.zirakusa.stone.nativeapp.data.library.user.SongFileDeleter
import com.zirakusa.stone.nativeapp.data.library.user.TwinInheritance
import com.zirakusa.stone.nativeapp.automation.gosbi.GosbiWriter

/** [unreadable]: carpetas elegidas que esta vez no se pudieron leer (permiso perdido, carpeta borrada…). */
data class CachedLibrary(val songs: List<Song>, val deletedSongs: List<Song>, val unreadable: List<String> = emptyList(),
    /** Ajustes › Archivos ocultos: chosen with «Ocultar» or recordings ([com.zirakusa.stone.core.Hidden]). */
    val hiddenSongs: List<Song> = emptyList(),
    /** Originales que no se enseñan porque está su conversión. */
    val convertedOriginals: Int = 0)

class LibraryRepository(context: Context) {
    private val appContext = context.applicationContext
    private val videoMetadata = VideoMetadataStore(context)
    private val preferences = context.getSharedPreferences("stone-native-library", Context.MODE_PRIVATE)
    private val cache = LibraryCache(context)
    private val scanner = FolderScanner(context)
    private val disposition = SongDispositionStore(context)
    private val imported = ImportedLibraryStore(context)
    private val mmpt2Songs = com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs(context)
    private val twins = TwinInheritance(context)
    private val policy = RefreshPolicy()
    private val device = DeviceMediaScanner(appContext)
    private val settings = com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore(appContext)

    /** Whole-device scanning is on and Android granted the media permission. */
    fun deviceScanActive(): Boolean = settings.read().deviceScan && DeviceMediaAccess.audioGranted(appContext)

    /** El índice es de Stone 1.x, que no leía MP3, FLAC, MP4…: hay que recorrer las carpetas una vez para sumarlos. */
    fun outdated(): Boolean = (folders + listOfNotNull(DEVICE_KEY.takeIf { deviceScanActive() })).any(cache::outdated)
    val hasSource: Boolean get() = folders.isNotEmpty() || deviceScanActive()

    /**
     * Folder songs win over MediaStore copies of the same file (they keep SAF write access). Other apps'
     * backups that Android indexes as audio are left out ([NotMusic]).
     */
    private fun merge(folderSongs: List<Song>, deviceSongs: List<Song>): List<Song> {
        val known = folderSongs.mapTo(HashSet()) { it.size to it.durationMs / 1000 }
        return (folderSongs + deviceSongs.filterNot { (it.size to it.durationMs / 1000) in known }).filterNot(NotMusic::matches)
    }
    val folders: List<String> get() = preferences.getStringSet("folders", null)
        ?.toList().orEmpty().ifEmpty { listOfNotNull(preferences.getString("folder", null)) }
    val folder: String? get() = folders.firstOrNull()

    /** Añade [uri]; las carpetas de [replacing] (las que ya no se pueden leer) se quitan, porque la nueva las sustituye. */
    fun selectFolder(uri: Uri, replacing: Collection<String> = emptyList()) {
        val selected = (folders.filterNot { it in replacing && it != uri.toString() } + uri.toString()).distinct()
        preferences.edit {
            putStringSet("folders", selected.toSet())
            putString("folder", selected.firstOrNull())
        }
    }
    /** Suma las `.mmpt2` de la carpeta del convertidor que se conocen (índice guardado), salvo las borradas en Stone. */
    private fun withMotor(songs: List<Song>): List<Song> {
        if (settings.convertDestination().isEmpty()) return songs
        val hidden = disposition.deletedIds() + disposition.purgedIds()
        val extra = cache.read(MOTOR_KEY).filterNot { it.id in hidden }
        return if (extra.isEmpty()) songs else (songs + extra).distinctBy { it.id }.sortedBy { it.title.lowercase() }
    }

    /**
     * Revisa la carpeta del convertidor por su cuenta (no espera al escaneo completo ni se corta al salir de Stone) y
     * guarda lo hallado; cada pocas canciones nuevas guarda el avance y llama a [progress]. Si la carpeta no se puede
     * leer, se conserva el índice anterior. Devuelve true si el índice cambió.
     */
    suspend fun refreshMotor(progress: () -> Unit = {}): Boolean = withContext(Dispatchers.IO) {
        val destination = settings.convertDestination()
        if (destination.isEmpty()) return@withContext false
        val saved = cache.read(MOTOR_KEY)
        val found = mmpt2Songs.songs(destination, saved) { partial -> cache.write(MOTOR_KEY, partial); progress() }
            ?: return@withContext false
        if (found == saved) return@withContext false
        cache.write(MOTOR_KEY, found)
        true
    }

    /** Lo último que se supo de la biblioteca, sin recorrer ninguna carpeta: es lo que se ve al abrir Stone. */
    suspend fun cached(): CachedLibrary = withContext(Dispatchers.IO) {
        val deviceSongs = if (deviceScanActive()) cache.read(DEVICE_KEY) else emptyList()
        entries(withMotor((merge(folders.flatMap(cache::read), deviceSongs) + imported.songs()).distinctBy { it.id }))
    }

    suspend fun refresh(manual: Boolean): CachedLibrary? {
        val trees = folders
        val scanDevice = deviceScanActive()
        if (trees.isEmpty() && !scanDevice) return null
        if (!policy.tryStart(manual, SystemClock.elapsedRealtime())) return null
        var success = false
        return try {
            val unreadable = mutableListOf<String>()
            val songs = withContext(Dispatchers.IO) {
                // Una carpeta que falla no tumba a las demás: se conserva lo que ya se sabía de ella y se avisa.
                val merged = trees.flatMap { tree ->
                    currentCoroutineContext().ensureActive()
                    val previous = cache.read(tree)
                    try {
                        if (!canRead(tree)) throw SecurityException("Stone ya no tiene permiso para esta carpeta")
                        scanner.scan(tree.toUri(), previous).also { cache.write(tree, it) }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) {
                        unreadable += tree
                        previous
                    }
                }.distinctBy { it.id }.sortedBy { it.title.lowercase() }
                val deviceSongs = if (scanDevice) device.scan().also { cache.write(DEVICE_KEY, it) } else emptyList()
                withMotor((merge(merged, deviceSongs).sortedBy { it.title.lowercase() } + imported.songs()).distinctBy { it.id })
            }
            success = true
            // La copia para Arka en Descargas/model es opcional: si Android no deja escribirla, la biblioteca sigue.
            runCatching { GosbiWriter.write(songs) }
            withContext(Dispatchers.IO) { entries(songs) }.copy(unreadable = unreadable)
        } finally { policy.finish(success, SystemClock.elapsedRealtime()) }
    }

    /** Android recuerda el permiso de la carpeta (también tras reiniciar o actualizar Stone). */
    private fun canRead(tree: String): Boolean =
        appContext.contentResolver.persistedUriPermissions.any { it.isReadPermission && it.uri.toString() == tree }

    fun delete(song: Song) = disposition.delete(song.id)
    fun restoreDeleted(song: Song) = disposition.restoreDeleted(song.id)
    fun hide(song: Song) = disposition.hide(song.id)
    fun show(song: Song) = disposition.show(song.id, Hidden.automatic(song, settings.read().scanFilter))

    /** Deletes the file from the device. Blocking I/O: call from a background dispatcher. */
    fun deletePermanently(song: Song): Boolean {
        if (!SongFileDeleter.delete(appContext, song.uri)) return false
        markPurged(song)
        return true
    }

    fun markPurged(song: Song) {
        disposition.purge(song.id)
        imported.remove(song.uri)
    }

    private fun entries(songs: List<Song>): CachedLibrary {
        val purged = disposition.purgedIds()
        val present = songs.filterNot { it.id in purged }.map(videoMetadata::applyToSong)
        val split = Hidden.split(present, disposition.deletedIds(), disposition.hiddenIds(), disposition.shownIds(),
            settings.read().scanFilter)
        // De un original y su conversión se ve solo la conversión (una oculta por la persona también cuenta; una en la
        // papelera, no: entonces vuelve a verse el original).
        val pairs = ConvertedTwins.of((split.visible + split.hidden).map { song ->
            val name = song.fileName.ifEmpty { LibraryFormats.nameOfUri(song.uri) }
            ConvertedTwins.File(song, name, own = LibraryFormats.isOwn(name))
        })
        runCatching { twins.apply(pairs) }
        return CachedLibrary(split.visible.filterNot { it.id in pairs }, split.deleted, hiddenSongs = split.hidden.filterNot { it.id in pairs },
            convertedOriginals = pairs.size)
    }

    private companion object { const val DEVICE_KEY = "device://mediastore"; const val MOTOR_KEY = "motor://mmpt2" }
}
