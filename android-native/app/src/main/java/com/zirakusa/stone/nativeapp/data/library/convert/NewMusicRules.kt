package com.zirakusa.stone.nativeapp.data.library.convert

/**
 * Reglas puras (sin Android) del aviso «Música nueva»: qué originales de la carpeta de origen del convertidor se
 * anuncian y cuáles ya se anunciaron. Un original se anuncia una sola vez; si se convierte o se borra, se olvida.
 */
object NewMusicRules {
    /** Clave estable de un original: su ruta dentro de la carpeta de origen («Rock/Canción.mp3»). */
    fun key(path: List<String>, name: String): String = (path + name).joinToString("/")

    /** Los pendientes ([pending]: sin salida en destino) que todavía no se anunciaron, en el mismo orden. */
    fun toAnnounce(pending: List<String>, announced: Set<String>): List<String> = pending.filterNot { it in announced }

    /** Lo que queda anunciado tras avisar: todo lo pendiente. Lo ya convertido o borrado sale de la lista. */
    fun remember(pending: List<String>): Set<String> = pending.toSet()

    /** «Rock/Canción_nueva.mp3» → «Canción nueva»: lo que la notificación enseña de cada original. */
    fun label(key: String): String = Mmpt2Naming.displayTitleOf(key.substringAfterLast('/'))
}
