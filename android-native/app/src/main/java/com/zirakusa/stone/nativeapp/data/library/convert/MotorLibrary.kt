package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.content.res.AssetFileDescriptor
import androidx.core.net.toUri

/**
 * Dada una canción o un video (su `content://`), abre el archivo para el motor. No mira la extensión: el motor sabe
 * por los primeros bytes si es un formato propio (lo decodifica él) o de los demás (lo decodifica Android).
 * Llamar fuera del hilo principal.
 */
class MotorLibrary(context: Context) {
    private val resolver = context.applicationContext.contentResolver

    /**
     * Descriptor ya separado (`detachFd`): pasa a ser del motor. El archivo es el tramo que empieza en [offset] y mide
     * [length] bytes (-1: hasta el final); algunas apps entregan un archivo metido dentro de otro.
     */
    data class Opened(val fd: Int, val offset: Long, val length: Long)

    /** Null si no se pudo abrir (borrado, sin permiso…). */
    fun open(source: String): Opened? {
        val opened = runCatching { resolver.openAssetFileDescriptor(source.toUri(), "r") }.getOrNull() ?: return null
        val length = opened.declaredLength.takeIf { it != AssetFileDescriptor.UNKNOWN_LENGTH } ?: -1
        return Opened(opened.parcelFileDescriptor.detachFd(), opened.startOffset, length)
    }
}
