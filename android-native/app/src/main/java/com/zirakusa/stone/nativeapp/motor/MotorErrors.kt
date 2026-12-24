package com.zirakusa.stone.nativeapp.motor

import android.content.res.Resources
import com.zirakusa.stone.nativeapp.R

/** Los códigos de error del motor ([MotorNative]) dichos a la persona, en su idioma. */
object MotorErrors {
    const val CODEC = "codec:"
    const val DAMAGED = "damaged"
    const val UNKNOWN = "unknown"
    const val TOO_LONG = "toolong"

    /** Otros textos (errores propios de un `.mmpt2`) se enseñan tal cual. */
    fun text(resources: Resources, code: String): String = when {
        code.startsWith(CODEC) -> resources.getString(R.string.play_error_codec, codecName(code.removePrefix(CODEC)))
        code == DAMAGED || code == UNKNOWN -> resources.getString(R.string.play_error_damaged)
        code == TOO_LONG -> resources.getString(R.string.conv_too_long)
        else -> code
    }

    /** `audio/alac` → `ALAC`, `video/hevc` → `HEVC`: lo que la persona reconoce o puede buscar. */
    fun codecName(mime: String): String =
        mime.substringAfter('/').removePrefix("x-").removePrefix("vnd.").uppercase().ifBlank { "?" }
}
