package com.zirakusa.stone.nativeapp.playback

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.os.Binder
import android.os.IBinder
import com.zirakusa.stone.nativeapp.BuildConfig
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.zirakusa.stone.nativeapp.playback.audio.PlaybackVolumeBoost
import com.zirakusa.stone.nativeapp.playback.audio.streamMusicRange
import com.zirakusa.stone.nativeapp.playback.control.AudioMode
import com.zirakusa.stone.nativeapp.playback.control.HardwareAcceleration
import com.zirakusa.stone.nativeapp.playback.control.StoneEcoEngine
import com.zirakusa.stone.nativeapp.playback.control.TrackTransitions
import com.zirakusa.stone.nativeapp.playback.diagnostics.AudioDiagnosticSnapshot
import com.zirakusa.stone.nativeapp.playback.diagnostics.AudioDiagnostics
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.playback.motor.MotorEffects
import com.zirakusa.stone.nativeapp.playback.motor.MotorPlayer
import com.zirakusa.stone.nativeapp.playback.session.StoneMediaSession

/**
 * Sole owner of playback: the Rust engine ([MotorPlayer]) and Android's media session. The UI binds to it in the
 * same process and talks to [player] directly; there is no Media3 anywhere.
 */
class StonePlaybackService : Service() {
    data class VolumeUiState(val percent: Int = 100, val revision: Long = 0,
        val visible: Boolean = false, val maxPercent: Int = AudioMode.BALANCED.maxVolumePercent)
    data class AudioDiagnosticUiState(val loudnessEnhancerDisabled: Boolean = false, val revision: Long = 0)
    companion object {
        @Volatile var instance: StonePlaybackService? = null
        @Volatile var playbackAudioSessionId: Int = 0; private set
        @Volatile var reportedAudioSessionId: Int = 0; private set
        @Volatile private var activePlayer: StonePlayer? = null
        @Volatile private var volumePercent: Int = 100
        @Volatile private var maxVolumePercent: Int = AudioMode.BALANCED.maxVolumePercent
        /** Software gain of the current mode (Dormilón attenuates; others are 1). */
        @Volatile private var modeGain: Float = 1f
        val currentModeGain: Float get() = modeGain
        /** Mode in use, so the volume overlay shows the moon only for Dormilón. */
        @Volatile var currentMode: AudioMode = AudioMode.BALANCED
            private set
        @Volatile private var lastAppliedNativeLevel: Int = -1
        @Volatile private var revision: Long = 0
        @Volatile private var diagnosticBoostDisabled = false
        private var volumeBoost: PlaybackVolumeBoost? = null
        private val mutableVolumeUi = MutableStateFlow(VolumeUiState())
        private val mutableAudioDiagnosticUi = MutableStateFlow(AudioDiagnosticUiState())
        val volumeUi = mutableVolumeUi.asStateFlow()
        val audioDiagnosticUi = mutableAudioDiagnosticUi.asStateFlow()

        private fun effectSessionId(): Int =
            reportedAudioSessionId.takeIf { it > 0 } ?: playbackAudioSessionId

        fun diagnosticState(
            player: StonePlayer? = activePlayer,
            audioFocusPolicy: String = "Motor: foco de audio (servicio)",
        ) = AudioDiagnostics.State(
            player = player,
            requestedAudioSessionId = playbackAudioSessionId,
            reportedAudioSessionId = reportedAudioSessionId,
            stoneVolumePercent = volumePercent,
            lastAppliedNativeLevel = lastAppliedNativeLevel,
            audioFocusPolicy = audioFocusPolicy,
            effects = if (diagnosticBoostDisabled) {
                "LoudnessEnhancer:disabled_for_diagnostic"
            } else volumeBoost?.diagnostics() ?: "LoudnessEnhancer:none",
        )

        /** Diagnostic-only A/B switch. It is intentionally not persisted. */
        fun setDiagnosticBoostDisabled(disabled: Boolean) {
            if (!BuildConfig.AUDIO_DIAGNOSTICS_ENABLED) return
            val service = instance
            val before = service?.let {
                AudioDiagnostics.capture(it, diagnosticState(), includeSystemEffects = true)
            }
            diagnosticBoostDisabled = disabled
            if (disabled) {
                volumeBoost?.disableForDiagnostics()
            } else if (service != null) {
                if (volumeBoost == null) volumeBoost = PlaybackVolumeBoost()
                volumeBoost?.attach(effectSessionId())
                volumeBoost?.setPercent(volumePercent, maxVolumePercent > 100)
            }
            val nextRevision = mutableAudioDiagnosticUi.value.revision + 1
            mutableAudioDiagnosticUi.value = AudioDiagnosticUiState(disabled, nextRevision)
            service?.let {
                AudioDiagnostics.log(it, "DiagnosticAB.loudnessEnhancerDisabled=$disabled", before,
                    diagnosticState(), includeSystemEffects = true)
            }
        }

        fun setVolumePercent(percent: Int, showOverlay: Boolean = true) {
            val service = instance
            val before = service?.let {
                AudioDiagnostics.capture(it, diagnosticState(), includeSystemEffects = false)
            }
            val requestedPercent = percent.coerceIn(0, maxVolumePercent)
            service?.let {
                val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val range = audioManager.streamMusicRange()
                val targetNativeLevel = if (requestedPercent <= 100) {
                    range.percentToLevel(requestedPercent)
                } else range.maxLevel

                // On the way down, remove the extra gain before changing the
                // Android level. This prevents a stale boost from surviving a
                // 300% -> native-volume transition.
                if (requestedPercent <= 100) {
                    volumeBoost?.setPercent(requestedPercent, allowBoost = false)
                }

                // Do not request the system UI: Android owns the actual stream
                // volume while Stone only presents its own optional overlay.
                lastAppliedNativeLevel = targetNativeLevel
                if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != targetNativeLevel) {
                    runCatching {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetNativeLevel,
                            AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE)
                    }.onFailure {
                        Log.w(AudioDiagnostics.TAG, "No se pudo aplicar STREAM_MUSIC=$targetNativeLevel", it)
                    }
                }

                val actualNativeLevel = runCatching {
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                }.getOrDefault(targetNativeLevel).coerceIn(range.minLevel, range.maxLevel)
                lastAppliedNativeLevel = actualNativeLevel
                val actualNativePercent = range.levelToPercent(actualNativeLevel)
                // Above 100% is valid only while Android is actually at its
                // maximum. If the device rejected the write, do not amplify a
                // lower hardware volume unexpectedly.
                volumePercent = if (requestedPercent > 100 && actualNativeLevel >= range.maxLevel) {
                    requestedPercent
                } else actualNativePercent
                if (requestedPercent > 100 && actualNativeLevel >= range.maxLevel) {
                    volumeBoost?.setPercent(volumePercent, maxVolumePercent > 100)
                } else {
                    volumeBoost?.setPercent(volumePercent, allowBoost = false)
                }
            } ?: run {
                // The service is normally alive before the UI can edit volume.
                // Keep this only as a short-lived request until Android can be
                // read; it is never persisted as a second volume source.
                volumePercent = requestedPercent
            }
            // At zero the player itself is muted too: this never depends on how the device's
            // audio path applies the stream volume.
            applyPlayerVolume()
            service?.ecoEngine?.setMuted(volumePercent <= 0)
            revision++
            mutableVolumeUi.value = VolumeUiState(volumePercent, revision, showOverlay, maxVolumePercent)
            service?.let {
                AudioDiagnostics.log(it, "Stone.setVolumePercent(requested=$percent,overlay=$showOverlay)",
                    before = before, state = diagnosticState(), includeSystemEffects = false)
            }
        }

        /**
         * Physical volume key while Stone is in the foreground: one Android level per press up
         * to 100 %, then 10 % of Stone amplification per press. Shows Stone's own overlay, so
         * the Activity consumes the key and Android's panel never appears. Returns false when
         * the service is not alive, letting Android handle the key as usual.
         */
        fun handleVolumeKey(up: Boolean): Boolean {
            val service = instance ?: return false
            val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val range = audioManager.streamMusicRange()
            val level = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val current = volumePercent
            val target = when {
                up && level >= range.maxLevel -> current.coerceAtLeast(100) + 10
                !up && current > 100 -> (current - 10).coerceAtLeast(100)
                else -> range.levelToPercent(level + if (up) 1 else -1)
            }
            setVolumePercent(target)
            return true
        }

        /** Reconciles Stone with Android after the user changed media volume outside Stone. */
        fun syncWithAndroidVolume(reason: String = "external") {
            val service = instance ?: return
            val before = AudioDiagnostics.capture(service, diagnosticState(), includeSystemEffects = false)
            val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val range = audioManager.streamMusicRange()
            val forceRouteReconcile = reason.startsWith("audio-devices")
            if (!forceRouteReconcile && lastAppliedNativeLevel >= 0 && current == lastAppliedNativeLevel) {
                // A route/session callback can arrive without a level change.
                // Reapply only the already selected policy; no stream write is made.
                if (volumePercent > 100 && current >= range.maxLevel) {
                    volumeBoost?.setPercent(volumePercent, maxVolumePercent > 100)
                }
                AudioDiagnostics.log(service, "Stone.syncWithAndroidVolume(no-change,reason=$reason)", before,
                    diagnosticState(), includeSystemEffects = false)
                return
            }
            // If the route changed but still reports the Android maximum, keep
            // an intentional Stone boost. A real external reduction will be
            // below the maximum and will collapse Stone to the native range.
            if (current >= range.maxLevel && volumePercent > 100) {
                lastAppliedNativeLevel = current
                volumeBoost?.setPercent(volumePercent, maxVolumePercent > 100)
                AudioDiagnostics.log(service,
                    "Stone.syncWithAndroidVolume(route-max-preserved,reason=$reason)", before,
                    diagnosticState(), includeSystemEffects = false)
                return
            }
            val percent = range.levelToPercent(current)
            setVolumePercent(percent, showOverlay = false)
            AudioDiagnostics.log(service, "Stone.syncWithAndroidVolume(changed=$current,reason=$reason)", before,
                diagnosticState(), includeSystemEffects = false)
        }

        fun setMaxVolumePercent(maxPercent: Int) {
            val service = instance
            val before = service?.let {
                AudioDiagnostics.capture(it, diagnosticState(), includeSystemEffects = false)
            }
            maxVolumePercent = maxPercent.coerceIn(100, 300)
            if (volumePercent > maxVolumePercent) {
                setVolumePercent(maxVolumePercent, showOverlay = false)
            } else {
                // A mode change can cross the boost policy without changing the volume.
                volumeBoost?.setPercent(volumePercent, maxVolumePercent > 100)
                mutableVolumeUi.value = mutableVolumeUi.value.copy(maxPercent = maxVolumePercent)
            }
            service?.let {
                AudioDiagnostics.log(it, "Stone.setMaxVolumePercent(requested=$maxPercent)", before,
                    diagnosticState(), includeSystemEffects = false)
            }
        }

        /** Crossfade multiplier (0..1) set by [TrackTransitions]. */
        @Volatile private var transitionFade: Float = 1f
        /** Sleep-timer fade multiplier (0..1) set by the view model. */
        @Volatile private var sleepFade: Float = 1f

        /** The one place that writes the player's volume: mode gain × fades, or 0 when muted. */
        fun applyPlayerVolume() {
            val target = if (volumePercent <= 0) 0f else modeGain * transitionFade * sleepFade
            activePlayer?.let { if (it.volume != target) it.volume = target }
        }

        fun setSleepFade(value: Float) { sleepFade = value.coerceIn(0f, 1f); applyPlayerVolume() }

        /** Applies the Reproducción sin pausas / Crossfade switches to the running player. */
        fun configureTransitions(gapless: Boolean, crossfade: Boolean, seconds: Int) {
            instance?.transitions?.configure(gapless, crossfade, seconds)
            instance?.ecoEngine?.setGaplessRequired(gapless)
        }

        /** The player, for the home-screen widget and the UI; null when the service is not running. */
        fun currentPlayer(): StonePlayer? = activePlayer

        fun hideVolumeOverlay(forRevision: Long) {
            if (mutableVolumeUi.value.revision == forRevision)
                mutableVolumeUi.value = mutableVolumeUi.value.copy(visible = false)
        }
    }
    /** In-process binding: the UI gets [player] straight from the service. */
    inner class LocalBinder : Binder() { val service: StonePlaybackService get() = this@StonePlaybackService }
    private val binder = LocalBinder()
    private var session: StoneMediaSession? = null
    /** The Rust engine; the only player. */
    val player: StonePlayer? get() = activePlayer
    private var ecoEngine: StoneEcoEngine? = null
    private var transitions: TrackTransitions? = null
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            logAudio("AudioManager.onAudioDevicesAdded(count=${addedDevices.size})", includeSystemEffects = true)
            syncWithAndroidVolume("audio-devices-added")
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            logAudio("AudioManager.onAudioDevicesRemoved(count=${removedDevices.size})", includeSystemEffects = true)
            syncWithAndroidVolume("audio-devices-removed")
        }
    }
    private val audioPlaybackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(
            configs: MutableList<android.media.AudioPlaybackConfiguration>,
        ) {
            logAudio("AudioManager.onPlaybackConfigChanged(count=${configs.size})")
        }
    }
    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            val event = "Settings.volume_music.onChange(uri=${uri?.lastPathSegment ?: "unknown"})"
            logAudio(event)
            // This callback is the bridge for physical buttons and the Android
            // volume panel. The guard in syncWithAndroidVolume prevents a
            // write-back loop after Stone changes the stream itself.
            syncWithAndroidVolume(event)
        }
    }

    private fun logAudio(
        event: String,
        before: AudioDiagnosticSnapshot? = null,
        includeSystemEffects: Boolean = false,
        player: StonePlayer? = activePlayer,
        audioFocusPolicy: String = "Motor: foco de audio (servicio)",
    ) {
        AudioDiagnostics.log(this, event, before,
            diagnosticState(player, audioFocusPolicy), includeSystemEffects)
    }

    override fun onCreate() {
        super.onCreate()
        com.zirakusa.stone.nativeapp.data.persistence.CrashLog.install(this)
        instance = this
        reportedAudioSessionId = 0
        AudioDiagnostics.reset()
        val before = AudioDiagnostics.capture(this, diagnosticState(player = null), includeSystemEffects = true)
        val player = MotorPlayer(this)
        player.addListener(object : StonePlayer.Listener {
            override fun onPlaybackStateChanged(state: Int) = logAudio("Motor.onPlaybackStateChanged($state)", player = player)
            override fun onIsPlayingChanged(isPlaying: Boolean) = logAudio("Motor.onIsPlayingChanged($isPlaying)", player = player)
            override fun onPlayerError(message: String) = logAudio("Motor.onPlayerError($message)", player = player)
        })
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        playbackAudioSessionId = audioManager.generateAudioSessionId()
        activePlayer = player
        player.addListener(StoneWidgetProvider.listener(applicationContext))
        AudioDiagnostics.log(this, "service.player-created", before,
            diagnosticState(player), includeSystemEffects = true)
        // Android is the source of truth at service start. Never restore a saved Stone volume.
        val volumeRange = audioManager.streamMusicRange()
        val initialNativeLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        lastAppliedNativeLevel = initialNativeLevel
        volumePercent = volumeRange.levelToPercent(initialNativeLevel)
        ecoEngine = StoneEcoEngine(applicationContext).also {
            it.apply(AudioMode.BALANCED)
        }
        logAudio("service.eco-engine-applied", player = player)
        val saved = StoneSettingsStore(this).read()
        transitionFade = 1f; sleepFade = 1f
        transitions = TrackTransitions(player) { fade -> transitionFade = fade; applyPlayerVolume() }.also {
            it.configure(saved.gapless, saved.crossfade, saved.crossfadeSeconds)
        }
        MotorEffects.leveling = saved.volumeLeveling
        ecoEngine?.setGaplessRequired(saved.gapless)
        volumeBoost = PlaybackVolumeBoost().apply { attach(playbackAudioSessionId) }
        setVolumePercent(volumePercent, showOverlay = false)
        if (diagnosticBoostDisabled) volumeBoost?.disableForDiagnostics()
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = StoneMediaSession(this, player, openApp)
        registerAudioDiagnostics()
        logAudio("service.media-session-created", includeSystemEffects = true, player = player)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        logAudio("service.onStartCommand(action=${intent?.action ?: "null"},startId=$startId)")
        if (session?.handle(intent?.action) != true) syncWithAndroidVolume("service.onStartCommand")
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = activePlayer
        logAudio("service.onTaskRemoved(playing=${player?.isPlaying},items=${player?.mediaItemCount})", player = player)
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        val before = AudioDiagnostics.capture(this, diagnosticState(), includeSystemEffects = true)
        unregisterAudioDiagnostics()
        transitions?.release()
        transitions = null
        session?.release()
        session = null
        activePlayer?.release()
        activePlayer = null
        StoneWidgetProvider.refresh(applicationContext)
        volumeBoost?.release()
        volumeBoost = null
        ecoEngine = null
        instance = null
        playbackAudioSessionId = 0
        reportedAudioSessionId = 0
        AudioDiagnostics.log(this, "service.onDestroy", before,
            diagnosticState(player = null), includeSystemEffects = false)
        super.onDestroy()
    }

    fun applyAudioMode(mode: AudioMode) {
        val before = AudioDiagnostics.capture(this, diagnosticState(), includeSystemEffects = false)
        modeGain = mode.gain
        currentMode = mode
        applyPlayerVolume()
        setMaxVolumePercent(mode.maxVolumePercent)
        ecoEngine?.apply(mode)
        (activePlayer as? com.zirakusa.stone.nativeapp.playback.motor.MotorPlayer)?.setPowerMode(mode)
        logAudio("service.applyAudioMode(${mode.key})", before)
    }

    fun applyHardwareAcceleration(mode: HardwareAcceleration) {
        val before = AudioDiagnostics.capture(this, diagnosticState(), includeSystemEffects = false)
        ecoEngine?.applyHardwareAcceleration(mode)
        logAudio("service.applyHardwareAcceleration(${mode.key})", before)
    }

    private fun registerAudioDiagnostics() {
        val audioManager = getSystemService(AudioManager::class.java) ?: return
        runCatching {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        }.onFailure { Log.w(AudioDiagnostics.TAG, "No se pudo registrar AudioDeviceCallback", it) }
        runCatching {
            if (AudioDiagnostics.enabled) {
                audioManager.registerAudioPlaybackCallback(audioPlaybackCallback,
                    Handler(Looper.getMainLooper()))
            }
        }.onFailure { Log.w(AudioDiagnostics.TAG, "No se pudo registrar AudioPlaybackCallback", it) }
        runCatching {
            contentResolver.registerContentObserver(
                Settings.System.getUriFor("volume_music"), false, volumeObserver)
        }.onFailure { Log.w(AudioDiagnostics.TAG, "No se pudo registrar el observador de volumen", it) }
    }

    private fun unregisterAudioDiagnostics() {
        val audioManager = getSystemService(AudioManager::class.java)
        runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
        runCatching {
            audioManager?.unregisterAudioPlaybackCallback(audioPlaybackCallback)
        }
        runCatching { contentResolver.unregisterContentObserver(volumeObserver) }
    }
}
