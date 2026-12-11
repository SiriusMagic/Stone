package com.zirakusa.stone.nativeapp.motor

/**
 * Puente con el núcleo Rust (`android-native/motor`, `libstone_motor.so`). Solo declara funciones: el trabajo
 * (leer el audio, convertir a `.mmpt2`, reproducir) lo hace Rust, sin recolector de basura.
 *
 * Los descriptores (`fd`) se entregan con `detachFd()`: desde ese momento son de Rust, que los cierra.
 */
object MotorNative {
    /** False en las pruebas de la JVM (no hay `.so`) o si el teléfono no pudo cargarlo. */
    val available: Boolean by lazy { runCatching { System.loadLibrary("stone_motor") }.isSuccess }

    /** Convierte cualquier audio soportado de [inFd] a `.mmpt2` en [outFd] (sin recomprimir). JSON `{"ok":true,…}` o `{"ok":false,"error"}`. */
    @JvmStatic external fun mmpt2Convert(inFd: Int, extension: String, outFd: Int, title: String): String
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

    // ── Reproductor (un número por reproductor, de playerCreate a playerRelease, desde un solo hilo) ──

    @JvmStatic external fun playerCreate(): Long
    @JvmStatic external fun playerRelease(handle: Long)
    /** `kind`: [KIND_ORIGINAL] o [KIND_MMPT2]. Carga sin empezar a sonar; false si no se pudo abrir. */
    @JvmStatic external fun playerLoad(handle: Long, id: Long, fd: Int, kind: Int, extension: String, startMs: Long): Boolean
    /** La siguiente, sin silencio entre ambas si comparten formato. */
    @JvmStatic external fun playerSetNext(handle: Long, id: Long, fd: Int, kind: Int, extension: String): Boolean
    @JvmStatic external fun playerClearNext(handle: Long)
    /** False si Android no dejó abrir la salida de sonido. */
    @JvmStatic external fun playerPlay(handle: Long): Boolean
    @JvmStatic external fun playerPause(handle: Long)
    @JvmStatic external fun playerSeek(handle: Long, ms: Long)
    @JvmStatic external fun playerVolume(handle: Long, volume: Float)
    @JvmStatic external fun playerStop(handle: Long)
    @JvmStatic external fun playerEqualizer(handle: Long, enabled: Boolean, values: IntArray)
    @JvmStatic external fun playerBoost(handle: Long, percent: Int)
    /** `[canción, posiciónMs, duraciónMs, sonando, cargando, terminó, avances]`; ver `Snapshot` en `motor/src/player.rs`. */
    @JvmStatic external fun playerState(handle: Long): LongArray?

    /** Ficha y formato de un `.mmpt2` (JSON, ver `Mmpt2Songs`); no lo reproduce. */
    @JvmStatic external fun mmpt2Info(fd: Int): String

    /** Bytes de la portada de un `.mmpt2` (bloque PICT), o null si no tiene. */
    @JvmStatic external fun mmpt2Cover(fd: Int): ByteArray?

    /**
     * Completa la ficha (etiquetas, portada, letra) del `.mmpt2` [mmptFd] con las de su original [srcFd] y la escribe
     * en [outFd], sin volver a codificar el audio. JSON `{"ok":true}` o `{"ok":false,"error"}`.
     */
    @JvmStatic external fun mmpt2Complete(srcFd: Int, extension: String, mmptFd: Int, outFd: Int, title: String): String

    /** Archivo original que el motor lee por su extensión (MP3, M4A, FLAC…). */
    const val KIND_ORIGINAL = 1
    /** `.mmpt2`, leído por partes desde el archivo (sin cargarlo entero). */
    const val KIND_MMPT2 = 2
}
