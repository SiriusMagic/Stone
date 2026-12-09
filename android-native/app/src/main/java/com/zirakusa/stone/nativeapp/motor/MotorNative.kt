package com.zirakusa.stone.nativeapp.motor

/**
 * Puente con el núcleo Rust (`android-native/motor`, `libstone_motor.so`). Solo declara funciones: el trabajo
 * (leer MP3/AAC/FLAC/OGG/WAV, convertir a `.mpt4`, el índice) lo hace Rust, sin recolector de basura.
 *
 * Los descriptores (`fd`) se entregan con `detachFd()`: desde ese momento son de Rust, que los cierra.
 * El índice vive en Rust y se maneja por un número (`handle`) desde un solo hilo, de `catalogOpen` a `catalogClose`.
 */
object MotorNative {
    /** False en las pruebas de la JVM (no hay `.so`) o si el teléfono no pudo cargarlo. */
    val available: Boolean by lazy { runCatching { System.loadLibrary("stone_motor") }.isSuccess }

    /** Lo que Rust avisa durante una conversión. */
    interface Listener {
        /** Milisegundos ya convertidos de la canción; devolver false la cancela. */
        fun onProgress(ms: Long): Boolean
        /** Portada encontrada en el original. */
        fun onCover(bytes: ByteArray)
    }

    @JvmStatic external fun catalogOpen(json: String): Long
    @JvmStatic external fun catalogClose(handle: Long)
    @JvmStatic external fun catalogJson(handle: Long): String
    /** `sources`: lista JSON de `{id,name,size,modified}`; devuelve los que faltan por convertir. */
    @JvmStatic external fun catalogPending(handle: Long, sources: String): String
    @JvmStatic external fun catalogFileName(handle: Long, source: String, title: String, artist: String): String
    /** Devuelve cuántas canciones tiene ya el índice, o -1 si algo no cuadra. */
    @JvmStatic external fun catalogPut(handle: Long, source: String, file: String, cover: String, info: String): Int
    /** Devuelve `{"ok":true,"info":{…}}` o `{"ok":false,"error":"…","cancelled":bool}`. */
    @JvmStatic external fun convert(inFd: Int, extension: String, outFd: Int, quality: Int, listener: Listener): String
}
