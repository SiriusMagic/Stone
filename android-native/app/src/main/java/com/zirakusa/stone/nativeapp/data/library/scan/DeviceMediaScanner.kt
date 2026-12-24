package com.zirakusa.stone.nativeapp.data.library.scan

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.zirakusa.stone.core.Recordings
import com.zirakusa.stone.core.Song
import kotlinx.coroutines.flow.MutableSharedFlow

/** Runtime permission needed to read every song and video indexed by Android. */
object DeviceMediaAccess {
    fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33) {
        arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
    } else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    private fun has(context: Context, permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun audioGranted(context: Context) = has(context, permissions().first())
    fun videoGranted(context: Context) = has(context, permissions().last())

    /** Emitted after the permission or the setting changes, so the library rescans at once. */
    val rescanRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emitted when what the library hides changed (the short/small filter, a restored copy): redraw from the index. */
    val reloadRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

/**
 * Reads Android's media index (MediaStore) like any music player does: fast, no folder
 * walking and no file opening. Ringtones, alarms and notification sounds are skipped.
 */
class DeviceMediaScanner(private val context: Context) {
    fun scan(): List<Song> = buildList {
        if (DeviceMediaAccess.audioGranted(context)) addAll(audio())
        if (DeviceMediaAccess.videoGranted(context)) addAll(video())
    }

    private fun audio(): List<Song> {
        val selection = "(${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 30000)" +
            " AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND ${MediaStore.Audio.Media.IS_ALARM} = 0" +
            " AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0"
        return query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, selection, video = false,
            arrayOf(MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM) + genreColumn())
    }

    /** MediaStore has a genre column for audio since Android 11. */
    private fun genreColumn(): Array<String> = if (Build.VERSION.SDK_INT >= 30) arrayOf(MediaStore.Audio.Media.GENRE) else emptyArray()

    private fun video(): List<Song> =
        query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "${MediaStore.Video.Media.DURATION} > 0", video = true,
            arrayOf(MediaStore.Video.Media.ARTIST, MediaStore.Video.Media.ALBUM))

    private fun query(collection: Uri, selection: String, video: Boolean, extra: Array<String>): List<Song> {
        val projection = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.TITLE,
            MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DURATION, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED, folderColumn()) + extra + pathColumns(video)
        val songs = mutableListOf<Song>()
        runCatching {
            context.contentResolver.query(collection, projection, selection, null, null)?.use { cursor ->
                fun text(index: Int) = cursor.getString(index)?.takeUnless { it == "<unknown>" }.orEmpty()
                fun column(name: String) = cursor.getColumnIndex(name)
                val genre = column("genre"); val path = column(pathColumn()); val marked = column("is_recording")
                while (cursor.moveToNext()) {
                    // Solo los formatos de la biblioteca ([LibraryFormats]); lo demás no se podría reproducir.
                    if (LibraryFormats.kindOf(text(2)) == null) continue
                    val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                    val name = text(2).substringBeforeLast('.')
                    val folder = text(6).let { if (folderColumn() == FOLDER_LEGACY) it.substringBeforeLast('/').substringAfterLast('/') else it }
                    songs += Song(uri.toString(), text(1).ifBlank { name }, text(7), text(8),
                        folder, cursor.getLong(3), cursor.getLong(4), cursor.getLong(5) * 1000L, isVideo = video,
                        genre = if (genre >= 0) text(genre) else "",
                        // Android 12+ marks the recorder's files; older phones: the folder and the name tell.
                        recording = !video && ((marked >= 0 && cursor.getInt(marked) == 1) ||
                            Recordings.matches(if (path >= 0) text(path) else folder, text(2))), fileName = text(2))
                }
            }
        }
        return songs
    }

    /** Where the file is («Recordings/», «WhatsApp/Media/WhatsApp Voice Notes/202349/») and, for audio on Android 12+, Android's own «is a recording». */
    private fun pathColumns(video: Boolean): Array<String> = listOfNotNull(pathColumn().takeIf { it != FOLDER_LEGACY || folderColumn() != FOLDER_LEGACY },
        "is_recording".takeIf { !video && Build.VERSION.SDK_INT >= 31 }).toTypedArray()

    @Suppress("DEPRECATION")
    private fun pathColumn() = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else FOLDER_LEGACY

    @Suppress("DEPRECATION")
    private fun folderColumn() = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        else FOLDER_LEGACY

    private companion object {
        @Suppress("DEPRECATION") val FOLDER_LEGACY = MediaStore.MediaColumns.DATA
    }
}
