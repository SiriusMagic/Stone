package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.motor.MotorNative

/**
 * Dada una canción o un video (su `content://`), abre lo que el motor reproduce: solo `.mmpt2` (audio) y `.mmpt5`
 * (video). Cualquier otro formato pasa antes por el convertidor ([Mmpt2Converter]). Llamar fuera del hilo principal.
 */
class MotorLibrary(context: Context) {
    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver

    /** Descriptor ya separado (`detachFd`): pasa a ser del motor. */
    data class Opened(val fd: Int, val kind: Int)

    /** El `.mmpt2` o `.mmpt5` de [source]; null si no se pudo abrir o no es de los nuestros. */
    fun open(source: String): Opened? {
        if (extensionOf(source) !in OWN) return null
        return file(source)?.let { Opened(it, MotorNative.KIND_MMPT2) }
    }

    /** Descriptor (`detachFd`) de un `.mmpt5`, para su video: pasa a ser del motor. Null si no es `.mmpt5`. */
    fun video(source: String): Int? = if (extensionOf(source) == "mmpt5") file(source) else null

    private fun file(source: String): Int? =
        runCatching { resolver.openFileDescriptor(source.toUri(), "r") }.getOrNull()?.detachFd()

    private fun extensionOf(source: String): String {
        val uri = source.toUri()
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }
        }.getOrNull().orEmpty()
        return name.ifEmpty { Uri.decode(source) }.substringBefore('?').substringAfterLast('.', "").lowercase()
    }

    private companion object { val OWN = setOf("mmpt2", "mmpt5") }
}
