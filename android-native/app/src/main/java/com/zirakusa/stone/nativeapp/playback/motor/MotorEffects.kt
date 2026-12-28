package com.zirakusa.stone.nativeapp.playback.motor

import com.zirakusa.stone.nativeapp.motor.MotorNative

/**
 * Ecualizador y refuerzo de volumen para el motor. Los ajustes llegan por el mismo sitio que antes
 * (`PlaybackEqualizer`, `PlaybackVolumeBoost`) y aquí se guardan para el reproductor activo y el siguiente.
 */
internal object MotorEffects {
    @Volatile var player: MotorPlayer? = null
    @Volatile private var eqEnabled = false
    @Volatile private var eqValues = IntArray(10)
    @Volatile private var boostPercent = 100
    @Volatile private var tempo = 1f

    fun equalizer(enabled: Boolean, values: IntArray) {
        eqEnabled = enabled; eqValues = values.copyOf(10)
        player?.onEngine(::apply)
    }

    /** 100 = sin refuerzo; hasta 300. */
    fun boost(percent: Int) {
        boostPercent = percent.coerceIn(100, 300)
        player?.onEngine(::apply)
    }

    /** «Igualar el volumen»: cada canción sube o baja entera para que todas suenen igual de fuerte. Llamar en el hilo principal. */
    var leveling: Boolean
        get() = level
        set(value) { if (level != value) { level = value; player?.levelingChanged() } }
    @Volatile private var level = false

    /** Velocidad de reproducción (0,5 a 2), sin cambiar el tono. */
    fun speed(value: Float) {
        tempo = value.coerceIn(.5f, 2f)
        player?.onEngine(::apply)
    }

    /** «Escuchar juntos»: todos los teléfonos van a velocidad normal; la elegida vuelve al salir. */
    var together: Boolean
        get() = steady
        set(value) { steady = value; player?.onEngine(::apply) }
    @Volatile private var steady = false

    /** En el hilo del motor. */
    fun apply(handle: Long) {
        if (handle == 0L) return
        MotorNative.playerEqualizer(handle, eqEnabled, eqValues)
        MotorNative.playerBoost(handle, boostPercent)
        MotorNative.playerSpeed(handle, if (steady) 1f else tempo)
    }
}
