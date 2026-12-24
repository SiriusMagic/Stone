package com.zirakusa.stone.nativeapp.data.library.tags

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.net.toUri
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import com.zirakusa.stone.nativeapp.data.library.scan.MediaInfo
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/** Contenedor de un video de la biblioteca: el propio (`.mmpt5`) u otro que decodifica Android. */
enum class VideoContainer(val extension: String) {
    MMPT5("mmpt5"), OTHER("");

    companion object {
        fun fromUri(value: String): VideoContainer =
            if (Uri.decode(value).substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT) == "mmpt5") MMPT5
            else OTHER
    }
}

data class VideoMetadataDraft(
    val title: String = "",
    val description: String = "",
    val author: String = "",
    val date: String = "",
    val genre: String = "",
    val album: String = "",
    /** Comma separated keywords, stored as the MP4 `keyw` tag. */
    val keywords: String = "",
    /** Song lyrics, stored as the MP4 `©lyr` tag (audio files only). */
    val lyrics: String = "",
    val thumbnailUri: String = "",
    /** True only when the user explicitly selected or removed the thumbnail. */
    val thumbnailChanged: Boolean = false,
)

data class StoredVideoMetadata(
    val draft: VideoMetadataDraft,
    val nativeFileWritten: Boolean = false,
)

class VideoMetadataStore(context: Context) {
    private val database = StoneDatabase.get(context)

    fun read(uri: String): StoredVideoMetadata? = runCatching {
        val value = database.getString(key(uri)) ?: return null
        val json = JSONObject(value)
        StoredVideoMetadata(
            draft = VideoMetadataDraft(
                title = json.optString("title"),
                description = json.optString("description"),
                author = json.optString("author"),
                date = json.optString("date"),
                genre = json.optString("genre"),
                album = json.optString("album"),
                keywords = json.optString("keywords"),
                thumbnailUri = json.optString("thumbnailUri"),
            ),
            nativeFileWritten = json.optBoolean("nativeFileWritten"),
        )
    }.getOrNull()

    fun save(uri: String, draft: VideoMetadataDraft, nativeFileWritten: Boolean) {
        database.putString(key(uri), JSONObject()
            .put("title", draft.title.trim())
            .put("description", draft.description.trim())
            .put("author", draft.author.trim())
            .put("date", draft.date.trim())
            .put("genre", draft.genre.trim())
            .put("album", draft.album.trim())
            .put("keywords", draft.keywords.trim())
            .put("thumbnailUri", draft.thumbnailUri)
            .put("nativeFileWritten", nativeFileWritten)
            .put("updatedAt", System.currentTimeMillis())
            .toString())
    }

    /** Applies only app-owned overrides; it never changes the media file. */
    fun applyToSong(song: Song): Song {
        if (!song.isVideo) return song
        val stored = read(song.uri)?.draft ?: return song
        return song.copy(
            title = stored.title.ifBlank { song.title },
            artist = stored.author.ifBlank { song.artist },
            artworkUri = stored.thumbnailUri.ifBlank { song.artworkUri },
        )
    }

    private fun key(uri: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "video.metadata.$digest"
    }
}

data class VideoMetadataDocument(
    val draft: VideoMetadataDraft,
    val container: VideoContainer,
    val nativeRead: Boolean,
    val nativeWriteAvailable: Boolean,
    val nativeFileWritten: Boolean,
)

data class VideoMetadataSaveResult(
    val nativeFileWritten: Boolean,
    val nativeFailureMessage: String? = null,
)

/** Keeps custom video artwork in the app's private storage, not as a transient gallery URI. */
class VideoArtworkStore(context: Context) {
    private val root = File(context.filesDir, "video-covers").also { it.mkdirs() }

    fun saveFromUri(context: Context, videoUri: String, imageUri: Uri): String {
        val source = context.contentResolver.openInputStream(imageUri)
            ?: error("No se pudo abrir la imagen seleccionada")
        val bitmap = source.use { input ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(imageUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "La imagen no es válida" }
            val sample = calculateSample(bounds.outWidth, bounds.outHeight)
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeStream(input, null, options)
        } ?: error("No se pudo decodificar la imagen")
        return saveBitmap(videoUri, bitmap)
    }

    fun saveBitmap(videoUri: String, bitmap: Bitmap): String {
        val target = fileFor(videoUri)
        val temporary = File(target.parentFile, ".${target.name}.tmp")
        try {
            FileOutputStream(temporary).use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                    "No se pudo guardar la miniatura"
                }
                output.fd.sync()
            }
            if (!temporary.renameTo(target)) {
                target.delete()
                check(temporary.renameTo(target)) { "No se pudo reemplazar la miniatura" }
            }
            return target.toUri().toString()
        } finally {
            temporary.delete()
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun fileFor(uri: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(root, "$digest.jpg")
    }

    private fun calculateSample(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > 1600) sample *= 2
        return sample
    }
}

/**
 * Ficha de un video para el editor: lo que trae el archivo y, encima, lo que la persona
 * cambió, guardado en la base de datos de Stone. El archivo no se reescribe.
 */
class VideoMetadataEditor(private val context: Context) {
    private val store = VideoMetadataStore(context)
    private val artwork = VideoArtworkStore(context)

    fun read(value: String): VideoMetadataDocument {
        val stored = store.read(value)
        val native = readNative(value)
        val fallbackTitle = value.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
        val draft = stored?.draft ?: VideoMetadataDraft()
        return VideoMetadataDocument(
            draft = draft.copy(
                title = draft.title.ifBlank { native.title.ifBlank { fallbackTitle } },
                author = draft.author.ifBlank { native.author },
                date = draft.date.ifBlank { native.date },
                genre = draft.genre.ifBlank { native.genre },
                description = draft.description.ifBlank { native.description },
                album = draft.album.ifBlank { native.album },
                keywords = draft.keywords.ifBlank { native.keywords },
            ),
            container = VideoContainer.fromUri(value),
            nativeRead = native.read,
            nativeWriteAvailable = false,
            nativeFileWritten = stored?.nativeFileWritten == true,
        )
    }

    fun save(value: String, draft: VideoMetadataDraft): VideoMetadataSaveResult {
        // La ficha de un video no se reescribe: los cambios se guardan en Stone (sin tocar el archivo).
        store.save(value, draft, nativeFileWritten = false)
        return VideoMetadataSaveResult(false, nativeFailureMessage = null)
    }

    fun saveImageFromGallery(value: String, imageUri: Uri): String =
        artwork.saveFromUri(context, value, imageUri)

    fun saveVideoFrame(value: String, bitmap: Bitmap): String = artwork.saveBitmap(value, bitmap)

    private data class NativeFields(
        val read: Boolean = false,
        val title: String = "",
        val author: String = "",
        val date: String = "",
        val genre: String = "",
        val description: String = "",
        val album: String = "",
        val keywords: String = "",
    )

    /** Lo que el archivo guarda en su ficha: la de un `.mmpt5` la lee el motor; la de los demás, Android. */
    private fun readNative(value: String): NativeFields {
        if (MediaFileIo.extension(context, value) != "mmpt5") return MediaInfo(context).info(value.toUri())?.let {
            NativeFields(read = true, title = it.title, author = it.artist, album = it.album, genre = it.genre, date = it.year)
        } ?: NativeFields()
        val info = Mmpt2Songs(context).info(value.toUri()) ?: return NativeFields()
        return NativeFields(read = true, title = info.title, author = info.artist, album = info.album,
            genre = info.genre, date = info.date.ifBlank { if (info.year > 0) info.year.toString() else "" },
            description = info.tags["COMMENT"].orEmpty())
    }
}
