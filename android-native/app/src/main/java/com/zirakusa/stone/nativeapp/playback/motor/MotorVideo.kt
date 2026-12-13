package com.zirakusa.stone.nativeapp.playback.motor

import android.net.Uri
import org.json.JSONObject

/**
 * Lo que [MotorPlayer] necesita para el video: qué dice Rust de cada `.mmpt5` (`MotorNative.videoProbe`) y cómo
 * se reconoce un video en la cola.
 */
internal object MotorVideo {
    /** Respuesta de `videoProbe`: tamaño (ya derecho), duración y si trae sonido; o por qué no se puede. */
    data class Probe(val ok: Boolean, val width: Int = 0, val height: Int = 0, val durationMs: Long = 0,
        val hasAudio: Boolean = false, val error: String = "")

    fun parse(json: String): Probe = runCatching {
        val o = JSONObject(json)
        if (!o.optBoolean("ok")) Probe(false, error = o.optString("error"))
        else Probe(true, o.optInt("width"), o.optInt("height"), o.optLong("durationMs"), o.optBoolean("hasAudio"))
    }.getOrElse { Probe(false, error = it.message.orEmpty()) }

    /** Un video: un `.mmpt5` (el único video que lee el motor), un tipo de video o un `content://…/video/…`. */
    fun isVideoUri(uri: String, mimeType: String? = null): Boolean =
        mimeType?.startsWith("video/") == true || "/video/" in uri ||
            Uri.decode(uri).lowercase().substringBefore('?').endsWith(".mmpt5")
}
