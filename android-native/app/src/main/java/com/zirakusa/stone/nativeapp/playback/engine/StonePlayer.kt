package com.zirakusa.stone.nativeapp.playback.engine

import android.view.Surface

/** Una canción o un video de la cola: lo que la sesión, la notificación y la interfaz muestran. */
data class StoneMedia(
    val mediaId: String,
    val uri: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    /** Portada extraída (dirección), si la hay. */
    val artworkUri: String = "",
    val isVideo: Boolean = false,
    /** Portada ya preparada para los controles del sistema (JPEG/PNG). */
    val artworkData: ByteArray? = null,
) {
    override fun equals(other: Any?) = other is StoneMedia && other.mediaId == mediaId && other.uri == uri &&
        other.title == title && other.artist == artist && other.album == album && other.artworkUri == artworkUri &&
        other.isVideo == isVideo && other.artworkData.contentEquals(artworkData)
    override fun hashCode() = 31 * mediaId.hashCode() + uri.hashCode()
}

/** Tamaño del video ya girado; 0×0 si no hay video. */
data class VideoSize(val width: Int, val height: Int) {
    companion object { val UNKNOWN = VideoSize(0, 0) }
}

/**
 * El reproductor de Stone visto desde la app: la cola, el estado y las órdenes. Lo implementa el motor Rust
 * ([com.zirakusa.stone.nativeapp.playback.motor.MotorPlayer]); no hay otro reproductor.
 * Todo se llama desde el hilo principal y los avisos llegan en él.
 */
interface StonePlayer {
    val mediaItemCount: Int
    fun getMediaItemAt(index: Int): StoneMedia
    val currentMediaItem: StoneMedia?
    val currentMediaItemIndex: Int
    val playbackState: Int
    val playWhenReady: Boolean
    val isPlaying: Boolean
    /** Posición en ms (avanza sola entre avisos). */
    val currentPosition: Long
    /** Duración en ms, o [TIME_UNSET] si aún no se sabe. */
    val duration: Long
    var repeatMode: Int
    /** Volumen del reproductor, 0..1 (modo, fundidos y temporizador). */
    var volume: Float
    val videoSize: VideoSize
    /** Por qué no suena, o null. */
    val playerError: String?
    /** false = suena junto con otras apps (no pide el foco de audio). */
    var handleAudioFocus: Boolean

    fun setMediaItems(items: List<StoneMedia>, startIndex: Int, startPositionMs: Long)
    fun addMediaItems(index: Int, items: List<StoneMedia>)
    fun moveMediaItem(from: Int, to: Int)
    fun removeMediaItem(index: Int)
    /** Cambia los datos de una entrada; si es la misma canción, sigue sonando sin cortar. */
    fun replaceMediaItem(index: Int, item: StoneMedia)
    fun clearMediaItems()
    fun prepare()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun seekToDefaultPosition(index: Int)
    fun seekToNext()
    fun seekToPrevious()
    fun hasNextMediaItem(): Boolean
    fun stop()
    fun release()
    fun setVideoSurface(surface: Surface?)

    fun addListener(listener: Listener)
    fun removeListener(listener: Listener)

    /** Qué cambió en un aviso. */
    class Events(private val flags: Int) {
        fun contains(event: Int) = flags and event != 0
        fun containsAny(vararg events: Int) = events.any(::contains)
    }

    interface Listener {
        /** Cualquier cambio (siempre llega, después de los avisos concretos). */
        fun onEvents(player: StonePlayer, events: Events) {}
        fun onIsPlayingChanged(isPlaying: Boolean) {}
        fun onMediaItemTransition(item: StoneMedia?, reason: Int) {}
        fun onPlaybackStateChanged(state: Int) {}
        fun onVideoSizeChanged(size: VideoSize) {}
        fun onPlayerError(message: String) {}
        /** Se saltó una canción que no se pudo abrir (la cola sigue); [message] dice cuál y por qué. */
        fun onSkipped(message: String) {}
        /** La superficie de video ya no sirve para lo que viene: la vista debe crear otra. */
        fun onVideoSurfaceSpent() {}
    }

    companion object {
        const val REPEAT_MODE_OFF = 0
        const val REPEAT_MODE_ONE = 1
        const val REPEAT_MODE_ALL = 2

        const val STATE_IDLE = 1
        const val STATE_BUFFERING = 2
        const val STATE_READY = 3
        const val STATE_ENDED = 4

        const val TIME_UNSET = Long.MIN_VALUE + 1

        const val EVENT_IS_PLAYING_CHANGED = 1
        const val EVENT_MEDIA_ITEM_TRANSITION = 2
        const val EVENT_PLAYBACK_STATE_CHANGED = 4
        const val EVENT_TIMELINE_CHANGED = 8
        const val EVENT_MEDIA_METADATA_CHANGED = 16
        const val EVENT_VIDEO_SIZE_CHANGED = 32
        const val EVENT_POSITION_DISCONTINUITY = 64
        const val EVENT_REPEAT_MODE_CHANGED = 128
        const val EVENT_PLAYER_ERROR = 256

        /** Motivos de [Listener.onMediaItemTransition]. */
        const val TRANSITION_AUTO = 0
        const val TRANSITION_SEEK = 1
        const val TRANSITION_PLAYLIST = 2
    }
}
