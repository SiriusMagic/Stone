package com.zirakusa.stone.nativeapp.playback.motor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat

/**
 * Lo que hace el reproductor de Stone por sí mismo: pedir el foco de audio (otra app que suena, una llamada),
 * pausar al desconectar los auriculares y mantener la CPU despierta mientras suena.
 */
internal class MotorFocus(context: Context, private val onPause: () -> Unit, private val onResume: () -> Unit,
    private val onDuck: (Boolean) -> Unit) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val wake = appContext.getSystemService(PowerManager::class.java)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Stone:motor")?.apply { setReferenceCounted(false) }
    private val main = Handler(Looper.getMainLooper())
    private var resumeOnGain = false
    private var noisyRegistered = false

    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        main.post {
            when (change) {
                AudioManager.AUDIOFOCUS_LOSS -> { resumeOnGain = false; onPause() }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { resumeOnGain = true; onPause() }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> onDuck(true)
                AudioManager.AUDIOFOCUS_GAIN -> {
                    onDuck(false)
                    if (resumeOnGain) { resumeOnGain = false; onResume() }
                }
            }
        }
    }

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        .setOnAudioFocusChangeListener(listener, main)
        .setWillPauseWhenDucked(false)
        .build()

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) { resumeOnGain = false; onPause() }
        }
    }

    /** Antes de sonar. Devuelve false si Android no da el foco (por ejemplo, durante una llamada). */
    fun acquire(): Boolean {
        val granted = audio?.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_FAILED
        if (!granted) return false
        if (!noisyRegistered) {
            ContextCompat.registerReceiver(appContext, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyRegistered = true
        }
        wake?.acquire(WAKE_TIMEOUT_MS)
        return true
    }

    /** Al pausar por decisión de la persona: suelta todo. */
    fun release() {
        resumeOnGain = false
        audio?.abandonAudioFocusRequest(request)
        if (noisyRegistered) { runCatching { appContext.unregisterReceiver(noisy) }; noisyRegistered = false }
        if (wake?.isHeld == true) wake.release()
    }

    /** Pausa pasajera (llamada): conserva el foco para volver solo. */
    fun pausedTransiently() {
        if (wake?.isHeld == true) wake.release()
    }

    private companion object {
        /** Se renueva en cada «reproducir»; evita que un fallo deje la CPU despierta para siempre. */
        const val WAKE_TIMEOUT_MS = 6 * 60 * 60 * 1000L
    }
}
