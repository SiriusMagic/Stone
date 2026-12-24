package com.zirakusa.stone.nativeapp.data.library.lyrics

import android.content.Context
import android.net.Uri
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs
import com.zirakusa.stone.nativeapp.data.library.convert.MotorLibrary
import com.zirakusa.stone.nativeapp.motor.MotorNative
import org.json.JSONObject

/**
 * La letra guardada dentro de una canción, como texto (LRC si tiene tiempos) o vacía: en un `.mmpt2`, su bloque LYRC; en
 * los demás, la etiqueta de letra (USLT de MP3, LYRICS de FLAC y OGG, ©lyr de M4A). La lee el motor, solo la cabecera.
 */
class EmbeddedLyricsReader(private val context: Context) {
    fun read(uri: Uri): String {
        Mmpt2Songs(context).info(uri)?.let { return lrc(it.lyrics) }
        if (!MotorNative.available) return ""
        val file = MotorLibrary(context).open(uri.toString()) ?: return ""
        return parseForeign(MotorNative.foreignTags(file.fd, file.offset, file.length))
    }

    companion object {
        /** Respuesta de `foreignTags` → letra, con saltos de línea normales. */
        fun parseForeign(json: String): String = runCatching {
            JSONObject(json).let { if (it.isNull("lyrics")) "" else it.getString("lyrics") }
        }.getOrDefault("").replace("\r\n", "\n").replace('\r', '\n').trim()

        /** (ms, texto) → texto; con algún tiempo, cada línea lleva su `[mm:ss.cc]`. */
        fun lrc(lines: List<Pair<Long, String>>): String {
            val timed = lines.any { it.first > 0 }
            return lines.joinToString("\n") { (ms, text) ->
                if (!timed) text
                else "[%02d:%02d.%02d]%s".format(java.util.Locale.ROOT, ms / 60_000, ms / 1000 % 60, ms % 1000 / 10, text)
            }
        }
    }
}
