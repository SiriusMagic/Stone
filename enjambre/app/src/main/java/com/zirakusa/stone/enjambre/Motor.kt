package com.zirakusa.stone.enjambre

/** El motor en Rust (`motor/src/puente.rs`). Las horas son µs de [ahora]; [abre] da el número que piden las demás. */
object Motor {
    init { System.loadLibrary("enjambre_motor") }

    /** El mismo reloj que usa Android para decir cuándo sale el sonido. */
    fun ahora() = System.nanoTime() / 1000

    @JvmStatic external fun abre(capitan: Boolean, nombre: String): Long
    @JvmStatic external fun cierra(n: Long)
    @JvmStatic external fun conexion(n: Long, quien: String, abierta: Boolean, ahora: Long)
    @JvmStatic external fun llega(n: Long, quien: String, bytes: ByteArray, ahora: Long)
    /** Avanza y devuelve lo que hay que enviar: destino, bytes, destino, bytes… */
    @JvmStatic external fun late(n: Long, ahora: Long): Array<Any>?
    @JvmStatic external fun ordena(n: Long, que: Int, a: Int, b: Int, ahora: Long)
    @JvmStatic external fun toca(n: Long, x: Float, y: Float, ahora: Long)
    @JvmStatic external fun estado(n: Long): String?
    /** Llena [pcm] con lo que saldrá por el altavoz en [sale]; devuelve cuánto se separaba de su sitio (s). */
    @JvmStatic external fun suena(n: Long, sale: Long, ritmo: Int, pcm: ShortArray): Double
    @JvmStatic external fun cuadro(n: Long, ahora: Long): FloatArray?

    const val PARAR = 0; const val TOCAR = 1; const val CANCION = 2; const val AFINAR = 3; const val MOVER = 4
    // Igual que en motor/src/pez.rs y musica.rs (lo comprueba MotorTest).
    const val PARTES = 5; const val LOMO = 16; const val CHICOS = 7
}
