package com.zirakusa.stone.nativeapp.playback.motor

import org.json.JSONObject

/**
 * Lo que [MotorPlayer] necesita para el video (fase 3): qué videos intenta el motor, qué dice Rust de cada uno
 * (`MotorNative.videoProbe`) y cómo se reconoce un video en la cola.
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

    /** Contenedores que lee el motor (MP4 y familia). MKV, WebM y AVI aún no. */
    private val MP4_MIMES = setOf("video/mp4", "video/quicktime", "video/3gpp", "video/3gpp2", "video/x-m4v", "video/mp4v-es")
    private val MP4_EXTENSIONS = setOf("mp4", "m4v", "mov", "3gp", "3g2")

    /** ¿Lo intenta el motor? `mime` del sistema (si se sabe) o la extensión de la dirección. */
    fun motorCanTry(mime: String?, uri: String): Boolean {
        if (!mime.isNullOrBlank()) return mime.lowercase() in MP4_MIMES
        return uri.substringBefore('?').substringAfterLast('.', "").lowercase() in MP4_EXTENSIONS
    }

    /** Un video: un `content://…/video/…` de MediaStore, un tipo de video o una extensión de video. */
    fun isVideoUri(uri: String, mimeType: String? = null): Boolean =
        mimeType?.startsWith("video/") == true || "/video/" in uri ||
            VIDEO_EXTENSIONS.any { uri.lowercase().substringBefore('?').endsWith(".$it") }

    private val VIDEO_EXTENSIONS = listOf("mp4", "m4v", "mkv", "webm", "3gp", "3g2", "mov", "avi")
}
