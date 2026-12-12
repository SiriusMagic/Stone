package com.zirakusa.stone.nativeapp.motor

/**
 * Puente con el núcleo Rust (`android-native/motor`, `libstone_motor.so`). Solo declara funciones: el trabajo
 * (convertir a `.mmpt2`/`.mmpt5`, leerlos y reproducirlos) lo hace Rust, sin recolector de basura.
 *
 * Los descriptores (`fd`) se entregan con `detachFd()`: desde ese momento son de Rust, que los cierra.
 */
object MotorNative {
    /** False en las pruebas de la JVM (no hay `.so`) o si el teléfono no pudo cargarlo. */
    val available: Boolean by lazy { runCatching { System.loadLibrary("stone_motor") }.isSuccess }

    // ── Convertidor: lo único que lee formatos ajenos (MP3, FLAC, M4A, MP4…) y los pasa a los nuestros ──

    /** Convierte el audio de [inFd] a `.mmpt2` en [outFd]. JSON `{"ok":true,…}` o `{"ok":false,"error"}`. */
    @JvmStatic external fun mmpt2Convert(inFd: Int, extension: String, outFd: Int, title: String): String

    /** Avance de una conversión larga, en milésimas; devolver false la cancela. */
    fun interface Progress { fun onProgress(perMille: Int): Boolean }

    /**
     * Convierte un video MP4 de [inFd] a `.mmpt5` en [outFd]: imagen con el códec propio (GSBV) y sonido con el de
     * `.mmpt2`. JSON `{"ok":true,"width","height","frames","silent"}` o `{"ok":false,"error","noVideo","cancelled"}`.
     */
    @JvmStatic external fun mmpt5Convert(inFd: Int, outFd: Int, title: String, progress: Progress): String

    // ── Video `.mmpt5`: lo decodifica el motor y lo pinta en la superficie, al compás del sonido ──

    /** `{"ok":true,"width","height","frames","durationMs","hasAudio"}` o `{"ok":false,"error"}`. */
    @JvmStatic external fun videoProbe(fd: Int): String
    /** Video de la canción [id] ya cargada (su sonido, del mismo `.mmpt5`), desde [startMs]. */
    @JvmStatic external fun playerVideoOpen(handle: Long, id: Long, fd: Int, startMs: Long): Boolean
    /** Superficie donde pintar (`null`: ninguna; el sonido sigue). */
    @JvmStatic external fun playerVideoSurface(handle: Long, surface: android.view.Surface?)
    @JvmStatic external fun playerVideoClose(handle: Long)

    // ── Reproductor (un número por reproductor, de playerCreate a playerRelease, desde un solo hilo) ──

    @JvmStatic external fun playerCreate(): Long
    @JvmStatic external fun playerRelease(handle: Long)
    /** `kind`: [KIND_MMPT2] (también el sonido de un `.mmpt5`). Carga sin empezar a sonar; false si no se pudo abrir. */
    @JvmStatic external fun playerLoad(handle: Long, id: Long, fd: Int, kind: Int, startMs: Long): Boolean
    /** La siguiente, sin silencio entre ambas si comparten formato. */
    @JvmStatic external fun playerSetNext(handle: Long, id: Long, fd: Int, kind: Int): Boolean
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

    /**
     * Cambia la ficha del `.mmpt2` [inFd] y escribe el archivo entero en [outFd]; el audio no se toca. [change]: JSON
     * con solo lo que cambia (`title`, `artist`, `album`, `genre`, `lyrics`, `removeCover`); [cover]: JPEG/PNG nuevo.
     */
    @JvmStatic external fun mmpt2Retag(inFd: Int, outFd: Int, change: String, cover: ByteArray?): String

    /** Tono de llamada: [lengthMs] del `.mmpt2` desde [startMs], en WAV (Android no suena `.mmpt2`). */
    @JvmStatic external fun mmpt2Ringtone(inFd: Int, outFd: Int, startMs: Long, lengthMs: Long): String

    /** Fotograma de un `.mmpt5` en [ms] con el lado mayor hasta [maxSide]: `[ancho, alto, ARGB…]` o null. */
    @JvmStatic external fun mmpt5Frame(fd: Int, ms: Long, maxSide: Int): IntArray?

    /** Bytes de la portada de un `.mmpt2` o `.mmpt5` (bloque PICT), o null si no tiene. */
    @JvmStatic external fun mmpt2Cover(fd: Int): ByteArray?

    /**
     * Completa la ficha (etiquetas, portada, letra) del `.mmpt2` [mmptFd] con las de su original [srcFd] y la escribe
     * en [outFd], sin volver a codificar el audio. JSON `{"ok":true}` o `{"ok":false,"error"}`.
     */
    @JvmStatic external fun mmpt2Complete(srcFd: Int, extension: String, mmptFd: Int, outFd: Int, title: String): String

    /** `.mmpt2` o `.mmpt5`, leído por partes desde el archivo (sin cargarlo entero). El motor no lee otra cosa. */
    const val KIND_MMPT2 = 2
}
