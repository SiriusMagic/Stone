package com.zirakusa.stone.nativeapp.playback.control

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lightweight playback policy. It owns no thread, service, timer, decoder or second player. */
class StoneEcoEngine(context: Context) {
    data class Diagnostics(
        val mode: AudioMode = AudioMode.BALANCED,
        val output: String = "Desconocida",
        val usb: Boolean = false,
        val offloadAvailable: Boolean = false,
        val strategy: String = "Motor de Stone"
    )

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val mutableDiagnostics = MutableStateFlow(Diagnostics())
    val diagnostics = mutableDiagnostics.asStateFlow()

    private var mode = AudioMode.BALANCED
    private var acceleration = HardwareAcceleration.AUTOMATIC

    fun apply(mode: AudioMode) {
        this.mode = mode
        applyPowerPolicy()
    }

    private var muted = false

    fun setMuted(value: Boolean) {
        if (muted == value) return
        muted = value
        applyPowerPolicy()
    }

    private var gaplessRequired = true

    fun setGaplessRequired(value: Boolean) {
        if (gaplessRequired == value) return
        gaplessRequired = value
        applyPowerPolicy()
    }

    fun applyHardwareAcceleration(mode: HardwareAcceleration) {
        acceleration = mode
        applyPowerPolicy()
    }

    /**
     * The Rust engine always decodes and processes the sound itself and writes it to AAudio, which follows
     * Android's active route (headphones, Bluetooth, USB DAC or speaker). This keeps only the description of
     * the profile and of the output for Ajustes › Diagnóstico.
     */
    private fun applyPowerPolicy() {
        val lowPower = !muted && mode.gain >= 1f && (mode == AudioMode.BATTERY || (mode == AudioMode.BALANCED &&
            (acceleration == HardwareAcceleration.FULL || acceleration == HardwareAcceleration.ADAPTIVE)))
        val strategy = when {
            mode == AudioMode.BATTERY -> "Ahorro: motor de Stone sin efectos, salida AAudio de bajo consumo"
            mode == AudioMode.SLEEPY -> "Dormilón: ganancia -20 dB (máximo 10 %) aplicada por software"
            mode == AudioMode.HIFI -> "Alta fidelidad: PCM en coma flotante del motor y ruta activa del sistema"
            else -> "Equilibrado: motor de Stone con sus efectos y ruta activa del sistema" +
                if (gaplessRequired) ", sin pausas" else ""
        }
        val output = inspectOutput()
        mutableDiagnostics.value = Diagnostics(mode, output.first, output.second,
            offloadAvailable = lowPower, strategy = strategy)
    }

    private fun inspectOutput(): Pair<String, Boolean> {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val device = devices.firstOrNull { it.type in EXTERNAL_OUTPUTS }
            ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: devices.firstOrNull()
            ?: return "Sin salida detectada" to false
        val usb = device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET
        val name = device.productName?.toString()?.takeIf { it.isNotBlank() }
            ?: when (device.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Altavoz del teléfono"
                else -> "Salida de audio"
            }
        return name to usb
    }

    private companion object {
        val EXTERNAL_OUTPUTS = setOf(
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        )
    }
}
