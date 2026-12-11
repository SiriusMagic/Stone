package com.zirakusa.stone.nativeapp.data.library.lyrics

import android.content.Context
import android.net.Uri
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Songs

/** La letra guardada dentro de un `.mmpt2` (bloque LYRC), como texto: LRC si tiene tiempos. Vacía si no tiene. */
class EmbeddedLyricsReader(private val context: Context) {
    fun read(uri: Uri): String = Mmpt2Songs(context).info(uri)?.let { lrc(it.lyrics) }.orEmpty()

    companion object {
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
