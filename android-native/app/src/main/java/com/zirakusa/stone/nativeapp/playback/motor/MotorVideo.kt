package com.zirakusa.stone.nativeapp.playback.motor

import com.zirakusa.stone.nativeapp.data.library.scan.LibraryFormats
import org.json.JSONObject

/**
 * Lo que [MotorPlayer] necesita para el video: qué dice Rust de cada uno (`MotorNative.videoProbe`) y cómo
 * se reconoce un video en la cola.
 */
internal object MotorVideo {
    /** Respuesta de `videoProbe`: tamaño (ya derecho), duración y si trae sonido; o por qué no se puede. [own]: `.mmpt5`. [noVideo]: solo tiene sonido. */
    data class Probe(val ok: Boolean, val width: Int = 0, val height: Int = 0, val durationMs: Long = 0,
        val hasAudio: Boolean = false, val own: Boolean = false, val noVideo: Boolean = false, val error: String = "")

    fun parse(json: String): Probe = runCatching {
        val o = JSONObject(json)
        if (!o.optBoolean("ok")) Probe(false, noVideo = o.optBoolean("noVideo"), error = o.optString("error"))
        else Probe(true, o.optInt("width"), o.optInt("height"), o.optLong("durationMs"), o.optBoolean("hasAudio"),
            own = o.optBoolean("own"))
    }.getOrElse { Probe(false, error = it.message.orEmpty()) }

    /** Un video: por su extensión (`.mmpt5`, MP4, MKV…), su tipo o un `content://…/video/…`. */
    fun isVideoUri(uri: String, mimeType: String? = null): Boolean =
        mimeType?.startsWith("video/") == true || "/video/" in uri ||
            LibraryFormats.kindOfUri(uri) == LibraryFormats.Kind.VIDEO
}
