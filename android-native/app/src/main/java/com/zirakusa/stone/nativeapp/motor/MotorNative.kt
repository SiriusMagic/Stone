package com.zirakusa.stone.nativeapp.motor

/**
 * Puente con el núcleo Rust (`android-native/motor`, `libstone_motor.so`). Solo declara funciones: el trabajo
 * (reproducir, convertir a `.mmpt2`/`.mmpt5` y leer sus fichas) lo hace Rust, sin recolector de basura. Los formatos
 * propios los decodifica el motor; los demás (MP3, AAC, FLAC, MP4…) los decodifica Android y el motor recibe el PCM.
 *
 * Errores: los que ve la persona llegan como código (`codec:<tipo>`, `damaged`, `unknown`, `toolong`) y los traduce
 * [MotorErrors].
 *
 * Los descriptores (`fd`) se entregan con `detachFd()`: desde ese momento son de Rust, que los cierra.
 */
object MotorNative {
    /** False en las pruebas de la JVM (no hay `.so`) o si el teléfono no pudo cargarlo. */
    val available: Boolean by lazy { runCatching { System.loadLibrary("stone_motor") }.isSuccess }

    // ── Convertidor: Android decodifica el original y el motor lo escribe en los formatos propios ──

    /** Convierte el audio de [inFd] a `.mmpt2` en [outFd]. JSON `{"ok":true,…}` o `{"ok":false,"error"}`. */
    @JvmStatic external fun mmpt2Convert(inFd: Int, extension: String, outFd: Int, title: String): String

    /** Avance de una conversión larga, en milésimas; devolver false la cancela. */
    fun interface Progress { fun onProgress(perMille: Int): Boolean }

    /**
     * Convierte un video corriente (MP4, MKV, WebM…) de [inFd] a `.mmpt5` en [outFd]: imagen con el códec propio (GSBV) y sonido con el de
     * `.mmpt2`. JSON `{"ok":true,"width","height","frames","silent"}` o `{"ok":false,"error","noVideo","cancelled"}`.
     */
    @JvmStatic external fun mmpt5Convert(inFd: Int, outFd: Int, title: String, progress: Progress): String

    // ── Video: `.mmpt5` lo decodifica el motor; los demás, el teléfono. Siempre al compás del sonido del motor ──
    // Un archivo es el tramo [offset, offset + length) de su descriptor; length -1 = hasta el final.

    /**
     * `{"ok":true,"width","height","durationMs","hasAudio","own"}` o `{"ok":false,"error","noVideo"}` (`noVideo`: el
     * archivo solo tiene sonido y se reproduce como canción).
     */
    @JvmStatic external fun videoProbe(fd: Int, offset: Long, length: Long): String
    /** Video de la canción [id] ya cargada (su sonido, del mismo archivo), desde [startMs]. */
    @JvmStatic external fun playerVideoOpen(handle: Long, id: Long, fd: Int, offset: Long, length: Long, startMs: Long): Boolean
    /** Superficie donde pintar (`null`: ninguna; el sonido sigue). */
    @JvmStatic external fun playerVideoSurface(handle: Long, surface: android.view.Surface?)
    @JvmStatic external fun playerVideoClose(handle: Long)

    // ── Reproductor (un número por reproductor, de playerCreate a playerRelease, desde un solo hilo) ──

    @JvmStatic external fun playerCreate(): Long
    @JvmStatic external fun playerRelease(handle: Long)
    /** Carga sin empezar a sonar. Null si se pudo abrir; si no, el código del error. */
    @JvmStatic external fun playerLoad(handle: Long, id: Long, fd: Int, offset: Long, length: Long, startMs: Long): String?
    /** La siguiente, sin silencio entre ambas aunque cambie el formato, la frecuencia o los canales. */
    @JvmStatic external fun playerSetNext(handle: Long, id: Long, fd: Int, offset: Long, length: Long): Boolean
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
    /** `[LUFS, pico]` de un archivo (decodifica medio minuto), o null si es silencio o no se pudo. */
    @JvmStatic external fun loudness(fd: Int, offset: Long, length: Long): FloatArray?
    /** «Igualar el volumen»: lo medido de la canción [id], antes o después de cargarla. Con [peak] 0 queda como está. */
    @JvmStatic external fun playerLevel(handle: Long, id: Long, lufs: Float, peak: Float)
    /** `[canción, posiciónMs, duraciónMs, sonando, cargando, terminó, avances]`; ver `Snapshot` en `motor/src/player.rs`. */
    @JvmStatic external fun playerState(handle: Long): LongArray?

    // ── «Escuchar juntos» (el grupo, en [TogetherNative]) ──

    /** Con [on], el motor sabe a qué hora se oye cada trozo; [adjustUs], lo que el altavoz tarda de más. */
    @JvmStatic external fun playerTogether(handle: Long, on: Boolean, adjustUs: Long)
    /** `[canción, posición, hora]` en µs de lo último entregado, o null si no suena o aún no se sabe la hora. */
    @JvmStatic external fun playerHeard(handle: Long): LongArray?
    /** 0 los dos lados del estéreo, 1 solo el izquierdo, 2 solo el derecho. */
    @JvmStatic external fun playerSide(handle: Long, side: Int)
    /** Un paso del invitado de [group]: carga de [dir] la canción que toca y la mantiene a la hora del anfitrión. */
    @JvmStatic external fun playerFollow(handle: Long, group: Long, dir: String, muted: Boolean, nowUs: Long): Boolean

    /** Ficha y formato de un `.mmpt2` (JSON, ver `Mmpt2Songs`); no lo reproduce. */
    @JvmStatic external fun mmpt2Info(fd: Int): String

    /**
     * Cambia la ficha del `.mmpt2` [inFd] y escribe el archivo entero en [outFd]; el audio no se toca. [change]: JSON
     * con solo lo que cambia (`title`, `artist`, `album`, `genre`, `lyrics`, `removeCover`); [cover]: JPEG/PNG nuevo.
     */
    @JvmStatic external fun mmpt2Retag(inFd: Int, outFd: Int, change: String, cover: ByteArray?): String

    /** Tono de llamada: [lengthMs] de la canción (de cualquier formato) desde [startMs], en WAV. */
    @JvmStatic external fun mmpt2Ringtone(inFd: Int, outFd: Int, startMs: Long, lengthMs: Long): String

    /** Fotograma de un `.mmpt5` en [ms] con el lado mayor hasta [maxSide]: `[ancho, alto, ARGB…]` o null. */
    @JvmStatic external fun mmpt5Frame(fd: Int, ms: Long, maxSide: Int): IntArray?

    /** Bytes de la portada de un `.mmpt2` o `.mmpt5` (bloque PICT), o null si no tiene. */
    @JvmStatic external fun mmpt2Cover(fd: Int): ByteArray?

    /**
     * Completa la ficha (etiquetas, portada, letra) del `.mmpt2` [mmptFd] con las de su original [srcFd] y la escribe
     * en [outFd], sin volver a codificar el audio. JSON `{"ok":true}` o `{"ok":false,"error"}`.
     */
    @JvmStatic external fun mmpt2Complete(srcFd: Int, mmptFd: Int, outFd: Int, title: String): String

    /**
     * Etiquetas de texto y letra de un archivo corriente (MP3, FLAC, OGG, Opus, M4A, MP4): `{"tags":{…},"lyrics":…|null}`.
     * Solo lee la cabecera; ni el audio ni la portada.
     */
    @JvmStatic external fun foreignTags(fd: Int, offset: Long, length: Long): String
}
