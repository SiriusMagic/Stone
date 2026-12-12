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
    /** Canciones convertidas para la biblioteca (JSON). `known`: lista JSON de originales que ya tiene Stone. */
    @JvmStatic external fun catalogLibrary(handle: Long, known: String): String
    /** `sources`: lista JSON de `{id,name,size,modified}`; devuelve los que faltan por convertir. */
    @JvmStatic external fun catalogPending(handle: Long, sources: String): String
    @JvmStatic external fun catalogFileName(handle: Long, source: String, title: String, artist: String): String
    /** Devuelve cuántas canciones tiene ya el índice, o -1 si algo no cuadra. */
    @JvmStatic external fun catalogPut(handle: Long, source: String, file: String, cover: String, info: String): Int
    /** Devuelve `{"ok":true,"info":{…}}` o `{"ok":false,"error":"…","cancelled":bool}`. */
    @JvmStatic external fun convert(inFd: Int, extension: String, outFd: Int, quality: Int, listener: Listener): String
    /** Convierte cualquier audio soportado de [inFd] a `.mmpt2` en [outFd] (sin recomprimir). JSON `{"ok":true,…}` o `{"ok":false,"error"}`. */
    @JvmStatic external fun mmpt2Convert(inFd: Int, extension: String, outFd: Int, title: String): String
    /** Canciones guardadas con más calidad que [quality]: JSON `[{"source","file","duration_ms"}]`. */
    @JvmStatic external fun catalogCompressible(handle: Long, quality: Int): String
    /** Anota la nueva calidad de una canción recomprimida; `false` si no está en el índice. */
    @JvmStatic external fun catalogRecompressed(handle: Long, source: String, quality: Int, channels: Int, bytes: Long): Boolean
    // ── Video (fase 3): MP4 leído en Rust, decodificado por el hardware del teléfono, pintado en la superficie ──
    /** `{"ok":true,"mime","width","height","rotation","durationMs","hasAudio"}` o `{"ok":false,"error"}`. */
    @JvmStatic external fun videoProbe(fd: Int): String
    /** Silencio de [durationMs] como canción [id]: el reloj de un video sin sonido. */
    @JvmStatic external fun playerLoadSilence(handle: Long, id: Long, durationMs: Long, startMs: Long): Boolean
    /** Video de la canción [id] ya cargada, desde [startMs]. */
    @JvmStatic external fun playerVideoOpen(handle: Long, id: Long, fd: Int, startMs: Long): Boolean
    /** Superficie donde pintar (`null`: ninguna; el sonido sigue). */
    @JvmStatic external fun playerVideoSurface(handle: Long, surface: android.view.Surface?)
    @JvmStatic external fun playerVideoClose(handle: Long)

    /** Vuelve a codificar un `.mpt4` en [quality]; mismo JSON que [convert] con `info` = `{quality,channels,bytes}`. */
    @JvmStatic external fun recompress(inFd: Int, outFd: Int, quality: Int, listener: Listener): String

    // ── Reproductor (un número por reproductor, de playerCreate a playerRelease, desde un solo hilo) ──

    @JvmStatic external fun playerCreate(): Long
    @JvmStatic external fun playerRelease(handle: Long)
    /** `kind`: [KIND_MPT4], [KIND_ORIGINAL] o [KIND_MMPT2]. Carga sin empezar a sonar; false si no se pudo abrir. */
    @JvmStatic external fun playerLoad(handle: Long, id: Long, fd: Int, kind: Int, extension: String, startMs: Long): Boolean
    /** La siguiente, sin silencio entre ambas si comparten formato. */
    @JvmStatic external fun playerSetNext(handle: Long, id: Long, fd: Int, kind: Int, extension: String): Boolean
    @JvmStatic external fun playerClearNext(handle: Long)
    /** False si Android no dejó abrir la salida de sonido. */
    @JvmStatic external fun playerPlay(handle: Long): Boolean
    @JvmStatic external fun playerPause(handle: Long)
    @JvmStatic external fun playerSeek(handle: Long, ms: Long)
    @JvmStatic external fun playerVolume(handle: Long, volume: Float)
    /** Velocidad 0,5 a 2 sin cambiar el tono (WSOLA en el motor). */
    @JvmStatic external fun playerSpeed(handle: Long, speed: Float)
    @JvmStatic external fun playerStop(handle: Long)
    @JvmStatic external fun playerEqualizer(handle: Long, enabled: Boolean, values: IntArray)
    @JvmStatic external fun playerBoost(handle: Long, percent: Int)
    /** `[canción, posiciónMs, duraciónMs, sonando, cargando, terminó, avances]`; ver `Snapshot` en `motor/src/player.rs`. */
    @JvmStatic external fun playerState(handle: Long): LongArray?

    /** Ficha y formato de un `.mmpt2` (JSON, ver `Mmpt2Songs`); no lo reproduce. */
    @JvmStatic external fun mmpt2Info(fd: Int): String

    const val KIND_MPT4 = 0
    const val KIND_ORIGINAL = 1
    /** `.mmpt2`, leído por partes desde el archivo (sin cargarlo entero). */
    const val KIND_MMPT2 = 2
}
