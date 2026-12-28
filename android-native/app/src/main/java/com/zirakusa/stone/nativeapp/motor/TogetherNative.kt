package com.zirakusa.stone.nativeapp.motor

/**
 * Las reglas de «Escuchar juntos» (`motor/src/juntos`). Aparte de [MotorNative] porque también funciona en las pruebas de
 * la JVM, que cargan el motor compilado para el PC (`stone.motor.host`). Las horas son µs de `System.nanoTime()`.
 */
internal object TogetherNative {
    val available: Boolean by lazy {
        runCatching { System.getProperty("stone.motor.host")?.let(System::load) ?: System.loadLibrary("stone_motor") }.isSuccess
    }

    /** Un grupo nuevo; el número vale hasta [close]. 0 si no se pudo. */
    @JvmStatic external fun open(host: Boolean, name: String): Long
    @JvmStatic external fun close(group: Long)
    @JvmStatic external fun connection(group: Long, who: String, open: Boolean)
    @JvmStatic external fun arrived(group: Long, who: String, bytes: ByteArray, nowUs: Long)
    /** Avanza y devuelve lo que hay que enviar: destino, bytes, destino, bytes… */
    @JvmStatic external fun beat(group: Long, nowUs: Long): Array<Any>?
    /** Lo que toca hacer con archivos y cola, en JSON (`do`: send, receive, cancel, add, refused). Null: nada. */
    @JvmStatic external fun todo(group: Long): String?
    /** Lo que enseña la pantalla; ver `estado` en `motor/src/juntos/puente.rs`. */
    @JvmStatic external fun state(group: Long, nowUs: Long): String?
    /** [what]: [READY], [FAILED], [MOVING] o [GONE]. */
    @JvmStatic external fun file(group: Long, key: String, what: Int, nowUs: Long)
    /** Se va a enviar [key] por [transfer]; con [size] 0, no se pudo abrir. */
    @JvmStatic external fun sending(group: Long, to: String, key: String, transfer: Long, size: Long)
    /** (Anfitrión) [key] va por [positionUs] y se oye a las [atUs]. */
    @JvmStatic external fun playing(group: Long, key: String, playing: Boolean, positionUs: Long, atUs: Long, nowUs: Long)
    /** (Anfitrión) la que suena y las siguientes, en JSON. */
    @JvmStatic external fun queue(group: Long, songs: String)
    @JvmStatic external fun allow(group: Long, on: Boolean)
    /** (Invitado) ofrece una canción de este teléfono. */
    @JvmStatic external fun offer(group: Long, song: String): Boolean

    const val READY = 0
    const val FAILED = 1
    const val MOVING = 2
    const val GONE = 3
}
