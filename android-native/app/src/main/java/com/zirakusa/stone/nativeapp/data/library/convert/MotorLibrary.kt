package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.motor.MotorNative

/**
 * Dada una canción (su `content://`), abre lo que el motor debe reproducir: el `.mmpt2` de la biblioteca, o el
 * original tal cual (el motor lo lee por su extensión). Llamar fuera del hilo principal.
 */
class MotorLibrary(context: Context) {
    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver

    /** Descriptor ya separado (`detachFd`): pasa a ser del motor. */
    data class Opened(val fd: Int, val kind: Int, val extension: String)

    fun open(source: String): Opened? {
        val uri = source.toUri()
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }
        }.getOrNull().orEmpty()
        val fd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
        val extension = name.ifEmpty { Uri.decode(source) }.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "mmpt2" -> Opened(fd.detachFd(), MotorNative.KIND_MMPT2, "mmpt2")
            else -> Opened(fd.detachFd(), MotorNative.KIND_ORIGINAL, extension)
        }
    }

    /** Descriptor (`detachFd`) del archivo original, para el video: pasa a ser del motor. */
    fun original(source: String): Int? =
        runCatching { resolver.openFileDescriptor(source.toUri(), "r") }.getOrNull()?.detachFd()
}
