package com.zirakusa.stone.nativeapp.data.library.scan

/**
 * Formatos que la biblioteca acepta (regla pura, sin Android): solo `.mmpt2` (audio) y `.mmpt5` (video).
 * Cualquier otro archivo (MP3, M4A, MP4, el `.mpt4` viejo…) no entra en la biblioteca; los formatos ajenos son del convertidor.
 */
object LibraryFormats {
    enum class Kind { AUDIO, VIDEO }

    /** Tipo de biblioteca del [name], o null si la biblioteca no lo lee. Sin distinguir mayúsculas. */
    fun kindOf(name: String): Kind? = when (name.substringAfterLast('.', "").lowercase()) {
        "mmpt2" -> Kind.AUDIO
        "mmpt5" -> Kind.VIDEO
        else -> null
    }

    /**
     * true si la dirección guardada apunta a un archivo que la biblioteca lee (por su último tramo, ya decodificado:
     * `…/document/primary%3AMusic%2Fa.mmpt2` → `a.mmpt2`). Sirve para tirar entradas viejas (MP3, `.mpt4`) de índices
     * guardados por versiones anteriores. Una dirección sin nombre de archivo (MediaStore) no pasa.
     */
    fun acceptsUri(uri: String): Boolean {
        val decoded = runCatching { java.net.URLDecoder.decode(uri.replace("+", "%2B"), "UTF-8") }.getOrDefault(uri)
        return kindOf(decoded.substringAfterLast('/')) != null
    }
}
