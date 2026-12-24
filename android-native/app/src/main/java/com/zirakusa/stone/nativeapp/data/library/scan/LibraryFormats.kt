package com.zirakusa.stone.nativeapp.data.library.scan

/**
 * Formatos que la biblioteca acepta (regla pura, sin Android): los propios, `.mmpt2` (audio) y `.mmpt5` (video), que
 * decodifica el motor, y los corrientes, que decodifica Android. Convertir es opcional.
 */
object LibraryFormats {
    enum class Kind { AUDIO, VIDEO }

    private val AUDIO = setOf("mmpt2", "mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav")
    private val VIDEO = setOf("mmpt5", "mp4", "m4v", "mkv", "webm", "mov", "3gp")

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    /** Tipo de biblioteca del [name], o null si la biblioteca no lo lee. Sin distinguir mayúsculas. */
    fun kindOf(name: String): Kind? = when (extensionOf(name)) {
        in AUDIO -> Kind.AUDIO
        in VIDEO -> Kind.VIDEO
        else -> null
    }

    /** `.mmpt2` o `.mmpt5`: los que lee y escribe el motor. */
    fun isOwn(name: String): Boolean = extensionOf(name).let { it == "mmpt2" || it == "mmpt5" }

    /**
     * Nombre del archivo al que apunta una dirección guardada, ya decodificado
     * (`…/document/primary%3AMusic%2Fa.mp3` → `a.mp3`), o vacío si la dirección no lo dice (MediaStore).
     */
    fun nameOfUri(uri: String): String {
        val plain = uri.substringBefore('?')
        val decoded = runCatching { java.net.URLDecoder.decode(plain.replace("+", "%2B"), "UTF-8") }.getOrDefault(plain)
        return decoded.substringAfterLast('/').substringAfterLast(':').takeIf { '.' in it }.orEmpty()
    }

    fun kindOfUri(uri: String): Kind? = kindOf(nameOfUri(uri))

    /** true si la dirección guardada apunta a un archivo que la biblioteca lee. Una sin nombre de archivo no pasa. */
    fun acceptsUri(uri: String): Boolean = kindOfUri(uri) != null
}
