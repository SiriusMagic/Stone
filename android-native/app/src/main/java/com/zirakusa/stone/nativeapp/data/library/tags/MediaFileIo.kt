package com.zirakusa.stone.nativeapp.data.library.tags

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.Process
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.net.toUri
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/** Acceso a archivos para el editor de etiquetas: permisos de Android, nombre, ruta y reescritura segura. */
object MediaFileIo {
    /** MediaStore files (found by "scan whole device") need the user's consent on Android 11+. */
    fun needsWriteConsent(context: Context, value: String): Boolean {
        val uri = value.toUri()
        if (Build.VERSION.SDK_INT < 30 || uri.authority != MediaStore.AUTHORITY) return false
        // "Acceso a todos los archivos" lets Stone edit any media file without a per-file dialog.
        if (hasAllFilesAccess()) return false
        return context.checkUriPermission(uri, Process.myPid(), Process.myUid(),
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != PackageManager.PERMISSION_GRANTED
    }

    /** Android 11+ "All files access" granted in system settings. */
    fun hasAllFilesAccess(): Boolean = Build.VERSION.SDK_INT >= 30 && runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)

    fun writeConsentRequest(context: Context, values: List<String>): IntentSender? =
        if (Build.VERSION.SDK_INT >= 30) MediaStore.createWriteRequest(context.contentResolver,
            values.map { it.toUri() }).intentSender else null

    /** File extension, also for MediaStore URIs that have none in their path. */
    fun extension(context: Context, value: String): String {
        val uri = value.toUri()
        val fromPath = Uri.decode(value).substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
        if (fromPath.isNotEmpty() && uri.authority != MediaStore.AUTHORITY) return fromPath.lowercase()
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull().orEmpty()
        return name.substringAfterLast('.', fromPath).lowercase()
    }

    fun open(context: Context, uri: Uri): FileInputStream =
        if (uri.scheme == "file") FileInputStream(File(uri.path!!))
        else ParcelFileDescriptor.AutoCloseInputStream(context.contentResolver.openFileDescriptor(uri, "r")
            ?: error("No se pudo abrir el archivo"))

    /** Positional writer; never in append mode so headers can be replaced in place. */
    fun openWritable(context: Context, uri: Uri): FileChannel =
        if (uri.scheme == "file") RandomAccessFile(File(uri.path!!), "rw").channel
        else ParcelFileDescriptor.AutoCloseOutputStream(context.contentResolver.openFileDescriptor(uri, "rw")
            ?: error("El proveedor no permite modificar este archivo")).channel

    /**
     * Sustituye el contenido de [uri] por el de [replacement] (ya escrito entero aparte), en el sitio y sin dejarlo
     * nunca roto: copia de seguridad sincronizada, marca de pendiente, escritura verificada (ver [SafeFileReplace]).
     */
    fun replaceWith(context: Context, uri: Uri, replacement: File) = safety(context).replace(target(context, uri), replacement)

    fun safety(context: Context): SafeFileReplace {
        val folder = File(context.filesDir, "tag-safety")
        val storage = context.getSystemService(android.os.storage.StorageManager::class.java)
        // The app's private files live on internal storage (UUID_DEFAULT). Allocatable bytes also count cache Android
        // would clear for the app, as the platform recommends; never less than the file system's own free space.
        return SafeFileReplace(folder) {
            maxOf(runCatching { storage.getAllocatableBytes(android.os.storage.StorageManager.UUID_DEFAULT) }.getOrDefault(0L),
                android.os.StatFs(context.filesDir.path).availableBytes)
        }
    }

    /** The person's file as a [SafeFileReplace.Target]. */
    fun target(context: Context, uri: Uri) = object : SafeFileReplace.Target {
        override val key = uri.toString()
        override fun read(): java.io.InputStream = MediaFileIo.open(context, uri)
        override fun open(): SafeFileReplace.Sink {
            val channel = openWritable(context, uri).apply { position(0) }
            return object : SafeFileReplace.Sink {
                override fun write(bytes: ByteArray, length: Int) {
                    val buffer = java.nio.ByteBuffer.wrap(bytes, 0, length)
                    while (buffer.hasRemaining()) channel.write(buffer)
                }
                override fun truncate(size: Long) { channel.truncate(size) }
                override fun sync() = channel.force(true)
                override fun close() = channel.close()
            }
        }
    }

    /** What [recoverPending] did: files put back, files waiting for the person's permission, files that cannot be recovered. */
    data class RecoveryReport(val restored: Int, val blocked: List<SafeFileReplace.Pending>, val lost: List<SafeFileReplace.Pending>)

    /**
     * Finishes saves the app could not finish (it died while writing), without asking anything. Runs from any part of
     * Stone that starts first (the screen, the player or Arka's channel), under [SafeFileReplace]'s lock, after the
     * edited copies left in the cache and backups no marker names are cleared. A file whose access Android took away
     * stays pending, untouched, until the screen asks the person for it ([RecoveryReport.blocked]); one whose backup is
     * gone is [RecoveryReport.lost] until the person is told. Meanwhile a new save of that file is refused, because
     * [SafeFileReplace.replace] first finishes the earlier one.
     */
    fun recoverPending(context: Context): RecoveryReport {
        AudioTagEditor.clearLeftovers(context)
        val safety = safety(context)
        safety.clearOrphans()
        var restored = 0
        val blocked = mutableListOf<SafeFileReplace.Pending>()
        val lost = mutableListOf<SafeFileReplace.Pending>()
        safety.pending().forEach { entry ->
            runCatching { safety.recover(entry, target(context, entry.key.toUri())) }.fold({
                when (it) {
                    SafeFileReplace.Recovery.RESTORED -> restored++
                    SafeFileReplace.Recovery.NO_BACKUP -> lost += entry
                    else -> Unit
                }
            }, { blocked += entry })
        }
        return RecoveryReport(restored, blocked, lost)
    }

    /** What to tell the person when a save failed: the safety refusals in their language, else the error itself. */
    fun describe(resources: android.content.res.Resources, error: Throwable): String = when (error) {
        is SafeFileReplace.NotEnoughSpace -> resources.getString(com.zirakusa.stone.nativeapp.R.string.tags_safe_no_space)
        is SafeFileReplace.Restored -> resources.getString(com.zirakusa.stone.nativeapp.R.string.tags_safe_restored)
        is SafeFileReplace.NotRestored -> resources.getString(com.zirakusa.stone.nativeapp.R.string.tags_safe_not_restored)
        is SafeFileReplace.Unfinished -> resources.getString(com.zirakusa.stone.nativeapp.R.string.tags_safe_pending)
        // Android 8 a 10 no dejan escribir en un archivo del índice del teléfono: hay que elegir su carpeta en Stone.
        is SecurityException -> resources.getString(com.zirakusa.stone.nativeapp.R.string.tags_needs_folder)
        else -> error.message.orEmpty()
    }

    /** Human readable location (/storage/...) for the editor's "Ruta del archivo". */
    fun displayPath(context: Context, value: String): String {
        val uri = value.toUri()
        if (uri.authority == MediaStore.AUTHORITY) runCatching {
            @Suppress("DEPRECATION")
            context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use {
                if (it.moveToFirst()) return it.getString(0) ?: value
            }
        }
        return filePath(uri) ?: Uri.decode(value)
    }

    private fun filePath(uri: Uri): String? = when {
        uri.scheme == "file" -> uri.path
        uri.authority == "com.android.externalstorage.documents" -> runCatching {
            val id = DocumentsContract.getDocumentId(uri)
            val volume = id.substringBefore(':')
            @Suppress("DEPRECATION")
            val root = if (volume.equals("primary", true)) Environment.getExternalStorageDirectory().path
                else "/storage/$volume"
            "$root/${id.substringAfter(':', "")}"
        }.getOrNull()
        else -> null
    }

    /** Ask Android to re-read the file so MediaStore (and every other player) sees the edit. */
    fun rescan(context: Context, value: String) {
        val uri = value.toUri()
        val path = when {
            uri.scheme == "file" -> uri.path
            uri.authority == "com.android.externalstorage.documents" -> runCatching {
                val id = DocumentsContract.getDocumentId(uri)
                val volume = id.substringBefore(':')
                val relative = id.substringAfter(':', "")
                @Suppress("DEPRECATION")
                val root = if (volume.equals("primary", true)) Environment.getExternalStorageDirectory().path
                    else "/storage/$volume"
                "$root/$relative"
            }.getOrNull()
            else -> null
        }
        if (path != null) MediaScannerConnection.scanFile(context.applicationContext, arrayOf(path), null, null)
        else if (uri.authority == MediaStore.AUTHORITY) runCatching {
            // Writes through a MediaStore URI are re-indexed when the descriptor closes;
            // the notification refreshes apps that already listed it.
            context.contentResolver.notifyChange(uri, null)
        }
    }
}
