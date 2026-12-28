package com.zirakusa.stone.nativeapp.motor

/**
 * Etiquetas de los archivos corrientes, escritas por el motor (`motor/src/etiquetar.rs`). Aparte de [MotorNative] porque
 * también funciona en las pruebas de la JVM, que cargan el motor compilado para el PC (`stone.motor.host`).
 */
internal object TagsNative {
    init { System.getProperty("stone.motor.host")?.let(System::load) ?: System.loadLibrary("stone_motor") }

    /** `{"title","artist","album","genre","language","lyrics"}`, o null si el archivo no se entiende. */
    @JvmStatic external fun read(path: String): String?
    @JvmStatic external fun cover(path: String): ByteArray?
    /** Cambia solo los campos que trae [changes] (vacío quita; `removeCover`). Null si se escribió y se comprobó; si no, el motivo. */
    @JvmStatic external fun write(path: String, changes: String, cover: ByteArray?): String?
}
