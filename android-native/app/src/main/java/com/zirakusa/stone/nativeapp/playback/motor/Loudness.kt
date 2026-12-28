package com.zirakusa.stone.nativeapp.playback.motor

import android.content.Context
import android.os.Process
import androidx.core.content.edit
import com.zirakusa.stone.nativeapp.data.library.convert.MotorLibrary
import com.zirakusa.stone.nativeapp.motor.MotorNative
import java.util.concurrent.Executors

/** What was measured of a song: how loud it sounds ([lufs]) and its highest peak (0..1). [NONE]: silence, or it can't be measured. */
data class Loudness(val lufs: Float, val peak: Float) {
    fun text() = "$lufs,$peak"
    companion object {
        val NONE = Loudness(0f, 0f)
        fun parse(text: String?): Loudness? = text?.split(',')?.mapNotNull(String::toFloatOrNull)
            ?.takeIf { it.size == 2 && it.all(Float::isFinite) }?.let { Loudness(it[0], it[1]) }
    }
}

/**
 * «Igualar el volumen»: how loud each song is, measured once by the engine (it decodes half a minute of it) and kept on
 * the phone by its address, never by its name. Files are only read.
 */
class LoudnessStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("loudness", Context.MODE_PRIVATE)
    private val library = MotorLibrary(context)
    private val worker = Executors.newSingleThreadExecutor { work ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); work.run() }, "stone-loudness")
    }

    fun known(uri: String): Loudness? = Loudness.parse(prefs.getString(key(uri), null))

    /** Measures [uri] in the background and hands it to [then] on that thread; not called when the file can't be opened. */
    fun measure(uri: String, then: (Loudness) -> Unit) {
        if (worker.isShutdown) return
        worker.execute {
            val found = known(uri) ?: runCatching {
                val file = library.open(uri) ?: return@execute
                MotorNative.loudness(file.fd, file.offset, file.length)?.let { Loudness(it[0], it[1]) } ?: Loudness.NONE
            }.getOrNull()?.also { keep(uri, it) } ?: return@execute
            then(found)
        }
    }

    internal fun keep(uri: String, value: Loudness) = prefs.edit {
        if (prefs.all.size >= MAX) clear()
        putString(key(uri), value.text())
    }

    fun release() { worker.shutdownNow() }

    /** Two hashes, so that two songs do not share a key; the address itself is not kept. */
    private fun key(uri: String) = "${uri.hashCode()}.${uri.reversed().hashCode()}.${uri.length}"

    internal companion object { const val MAX = 5_000 }
}
