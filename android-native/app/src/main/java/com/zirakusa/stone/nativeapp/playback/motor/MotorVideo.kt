package com.zirakusa.stone.nativeapp.playback.motor

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import org.json.JSONObject

/**
 * Lo que [MotorPlayer] necesita para el video (fase 3): qué videos intenta el motor, qué dice Rust de cada uno
 * (`MotorNative.videoProbe`) y de dónde sale la superficie donde pinta.
 */
internal object MotorVideo {
    /** Respuesta de `videoProbe`: tamaño ya girado, duración y si trae sonido; o por qué no se puede. */
    data class Probe(val ok: Boolean, val width: Int = 0, val height: Int = 0, val durationMs: Long = 0,
        val hasAudio: Boolean = false, val error: String = "")

    fun parse(json: String): Probe = runCatching {
        val o = JSONObject(json)
        if (!o.optBoolean("ok")) Probe(false, error = o.optString("error"))
        else Probe(true, o.optInt("width"), o.optInt("height"), o.optLong("durationMs"), o.optBoolean("hasAudio"))
    }.getOrElse { Probe(false, error = it.message.orEmpty()) }

    /** Contenedores que lee el motor (MP4 y familia). MKV, WebM y AVI siguen con el reproductor anterior. */
    private val MP4_MIMES = setOf("video/mp4", "video/quicktime", "video/3gpp", "video/3gpp2", "video/x-m4v", "video/mp4v-es")
    private val MP4_EXTENSIONS = setOf("mp4", "m4v", "mov", "3gp", "3g2")

    /** ¿Lo intenta el motor? `mime` del sistema (si se sabe) o la extensión de la dirección. */
    fun motorCanTry(mime: String?, uri: String): Boolean {
        if (!mime.isNullOrBlank()) return mime.lowercase() in MP4_MIMES
        return uri.substringBefore('?').substringAfterLast('.', "").lowercase() in MP4_EXTENSIONS
    }

    /** La superficie de lo que mande la pantalla (por la sesión llega como `Surface`). */
    fun surfaceOf(output: Any?): Surface? = when (output) {
        is Surface -> output.takeIf { it.isValid }
        is SurfaceHolder -> output.surface?.takeIf { it.isValid }
        is SurfaceView -> output.holder.surface?.takeIf { it.isValid }
        is TextureView -> output.surfaceTexture?.let(::Surface)
        else -> null
    }
}
