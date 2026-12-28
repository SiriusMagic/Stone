package com.zirakusa.stone.enjambre

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.os.Process

/** Saca por el altavoz lo que da el motor, diciéndole en qué momento exacto saldrá cada trozo. */
class Sonido(context: Context, private val motor: () -> Long) {
    private val manager = context.getSystemService(AudioManager::class.java)
    @Volatile private var vivo = false
    @Volatile private var callado = false
    /** Lo que tarda de más este altavoz (µs): se adelanta otro tanto. */
    @Volatile var ajusteUs = 0L
    private var hilo: Thread? = null

    private val forma = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    // Una llamada o un video en este teléfono: se calla él solo; el enjambre sigue.
    private val foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(forma)
        .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener { callado = it != AudioManager.AUDIOFOCUS_GAIN }.build()

    fun empieza() {
        if (vivo) return
        vivo = true
        callado = manager.requestAudioFocus(foco) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hilo = Thread(::toca, "altavoz").apply { start() }
    }

    fun para() {
        if (!vivo) return
        vivo = false
        hilo?.join(500)
        hilo = null
        manager.abandonAudioFocusRequest(foco)
    }

    private fun toca() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val ritmo = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC).coerceIn(8000, 96_000)
        val trozo = ShortArray(ritmo / 100) // 10 ms
        val minimo = AudioTrack.getMinBufferSize(ritmo, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val pista = runCatching {
            AudioTrack.Builder().setAudioAttributes(forma)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(ritmo).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(minimo, trozo.size * 2 * 8)).setTransferMode(AudioTrack.MODE_STREAM).build()
        }.getOrNull() ?: return
        try {
            pista.play()
            val hora = HoraDeSalida(ritmo)
            val marca = AudioTimestamp()
            var escritas = 0L
            var proxima = 0L
            while (vivo) {
                val ahora = System.nanoTime()
                if (ahora >= proxima) {
                    // Al principio Android no sabe la hora de salida: se pregunta en cada trozo hasta que la dé.
                    if (pista.getTimestamp(marca) && marca.framePosition > 0) { hora.lee(marca.framePosition, marca.nanoTime); proxima = ahora + 100_000_000 }
                    // Algunos teléfonos nunca la dan: pasado un segundo, se calcula con lo que falta por salir.
                    else if (escritas > ritmo) { hora.lee(pista.playbackHeadPosition.toLong() and 0xFFFFFFFFL, ahora); proxima = ahora + 100_000_000 }
                }
                trozo.fill(0)
                if (hora.lista && !callado) Motor.suena(motor(), hora.de(escritas) + ajusteUs, ritmo, trozo)
                val n = pista.write(trozo, 0, trozo.size)
                if (n < 0) break
                escritas += n
            }
        } finally { runCatching { pista.pause(); pista.flush() }; pista.release() }
    }
}
