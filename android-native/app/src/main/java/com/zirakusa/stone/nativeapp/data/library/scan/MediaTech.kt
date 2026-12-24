package com.zirakusa.stone.nativeapp.data.library.scan

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri

/** Datos técnicos de un video corriente (códec, fps, canales…) con las mismas claves que la ficha de un `.mmpt5`. */
object MediaTech {
    fun read(context: Context, uri: Uri): Map<String, String> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            buildMap {
                for (index in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(index)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    fun number(key: String) = if (format.containsKey(key)) runCatching { format.getInteger(key) }.getOrNull() else null
                    when {
                        mime.startsWith("video/") && "VIDEO_CODEC" !in this -> {
                            put("VIDEO_CODEC", mime.removePrefix("video/"))
                            number(MediaFormat.KEY_FRAME_RATE)?.let { put("FPS", it.toString()) }
                        }
                        mime.startsWith("audio/") && "AUDIO_CODEC" !in this -> {
                            put("AUDIO_CODEC", mime.removePrefix("audio/"))
                            number(MediaFormat.KEY_CHANNEL_COUNT)?.let { put("CHANNELS", it.toString()) }
                            number(MediaFormat.KEY_SAMPLE_RATE)?.let { put("SAMPLE_RATE", "$it Hz") }
                            number(MediaFormat.KEY_BIT_RATE)?.let { put("AUDIO_BITRATE", "${it / 1000} kbps") }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            emptyMap()
        } finally {
            extractor.release()
        }
    }
}
