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
}
