package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.motor.MotorNative
import org.json.JSONObject

/**
 * Dada una canción (su `content://` original), abre lo que el motor debe reproducir: su `.mpt4` de la carpeta de
 * destino si ya está convertida, o el original mientras tanto. El índice se vuelve a leer cuando la conversión avanza.
 * Llamar fuera del hilo principal (lee la carpeta).
 */
class MotorLibrary(context: Context) {
    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver
    private var files: Map<String, Uri> = emptyMap()
    private var loadedKey = ""

    /** Descriptor ya separado (`detachFd`): pasa a ser del motor. */
    data class Opened(val fd: Int, val kind: Int, val extension: String)

    fun open(source: String): Opened? {
        refresh()
        files[source]?.let { converted ->
            runCatching { resolver.openFileDescriptor(converted, "r") }.getOrNull()?.let {
                return Opened(it.detachFd(), MotorNative.KIND_MPT4, "mpt4")
            }
        }
        val uri = source.toUri()
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0).orEmpty() else ""
            }
        }.getOrNull().orEmpty()
        val fd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
        val extension = name.ifEmpty { Uri.decode(source) }.substringAfterLast('.', "").lowercase()
        // Una canción de la carpeta de destino ya es un `.mpt4` o un `.mmpt2`: se reproduce desde ese archivo.
        return when (extension) {
            "mpt4" -> Opened(fd.detachFd(), MotorNative.KIND_MPT4, "mpt4")
            "mmpt2" -> Opened(fd.detachFd(), MotorNative.KIND_MMPT2, "mmpt2")
            else -> Opened(fd.detachFd(), MotorNative.KIND_ORIGINAL, extension)
        }
    }

    /** Descriptor (`detachFd`) del archivo original, para el video: pasa a ser del motor. */
    fun original(source: String): Int? =
        runCatching { resolver.openFileDescriptor(source.toUri(), "r") }.getOrNull()?.detachFd()

    private fun refresh() {
        val folder = StoneSettingsStore(appContext).motorFolder()
        val state = LibraryConverter.state.value
        val key = "$folder|${state.converted}|${state.phase}"
        if (key == loadedKey) return
        loadedKey = key
        files = if (folder.isEmpty()) emptyMap() else runCatching { read(folder.toUri()) }.getOrDefault(emptyMap())
    }

    private fun read(tree: Uri): Map<String, Uri> {
        val root = SafFolder(resolver, tree, DocumentsContract.buildDocumentUriUsingTree(tree,
            DocumentsContract.getTreeDocumentId(tree)))
        val entries = JSONObject(root.readText(LibraryConverter.CATALOG) ?: return emptyMap()).optJSONObject("entries")
            ?: return emptyMap()
        return buildMap {
            entries.keys().forEach { source ->
                val file = entries.optJSONObject(source)?.optString("file").orEmpty()
                root.uri(file)?.let { put(source, it) }
            }
        }
    }
}
