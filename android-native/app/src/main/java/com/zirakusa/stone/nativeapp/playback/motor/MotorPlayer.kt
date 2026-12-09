package com.zirakusa.stone.nativeapp.playback.motor

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.zirakusa.stone.nativeapp.data.library.convert.MotorLibrary
import com.zirakusa.stone.nativeapp.motor.MotorNative
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * El reproductor de Stone: la sesión de Android y la interfaz lo ven como cualquier `Player`, pero el sonido lo
 * decodifica, procesa y entrega el motor Rust ([MotorNative]); ExoPlayer ya no toca la música.
 * Video (fase 3): los MP4 los lee Rust y los decodifica el hardware del teléfono, sincronizados con el sonido.
 * Si un video no se puede (otro contenedor, códec o sonido), [onUnsupported] lo pasa al reproductor anterior.
 *
 * Hilos: el estado de la cola vive en el hilo principal; todas las llamadas a Rust van por un único hilo propio
 * ([worker]), que también pregunta el estado del motor cada [POLL_MS].
 */
@OptIn(UnstableApi::class)
class MotorPlayer(context: Context) : SimpleBasePlayer(Looper.getMainLooper()) {
    /** Una entrada de la cola; su identidad distingue dos veces la misma canción. */
    private class Item(val media: MediaItem)

    private data class Snap(val track: Long = -1, val positionMs: Long = 0, val durationMs: Long = 0,
        val playing: Boolean = false, val buffering: Boolean = false, val ended: Boolean = false,
        val advanced: Long = 0, val atRealtime: Long = 0)

    private val library = MotorLibrary(context)
    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "stone-motor-player") }
    private val main = Handler(Looper.getMainLooper())
    private val focus = MotorFocus(context, onPause = { pauseFromSystem() }, onResume = { startPlayback() },
        onDuck = { ducked = it; pushVolume() })
    private var handle = 0L // solo en worker
    private var poll: ScheduledFuture<*>? = null

    // Estado (hilo principal).
    private var items = listOf<Item>()
    private var index = 0
    private var playWhenReady = false
    private var playbackState = Player.STATE_IDLE
    private var repeat = Player.REPEAT_MODE_OFF
    private var shuffle = false
    private var volume = 1f
    private var ducked = false
    private var error: PlaybackException? = null
    private var snap = Snap()
    /** Número de Rust → entrada de la cola. */
    private val tracks = HashMap<Long, Item>()
    private var counter = 0L
    private var nextId = 0L
    private var lastAdvanced = 0L
    private var loaded: Item? = null
    /** Posición pedida mientras el motor aún no confirma (carga o salto). */
    private var pendingPositionMs = 0L
    private var pending = false
    private var autoTransition = false
    /** Tamaño del video que suena (ya girado); desconocido si es música. */
    private var videoSize = VideoSize.UNKNOWN
    /** Superficie donde pinta el video (la manda la pantalla por la sesión). */
    private var surface: Surface? = null

    /**
     * Un video que el motor no puede poner: el servicio pasa la cola al reproductor anterior, desde el mismo punto.
     * Recibe la cola, el índice, la posición, si sonaba y el motivo.
     */
    var onUnsupported: ((List<MediaItem>, Int, Long, Boolean, String) -> Unit)? = null

    init {
        worker.execute { handle = MotorNative.playerCreate(); MotorEffects.apply(handle) }
        MotorEffects.player = this
    }

    private val commands = Player.Commands.Builder().addAllCommands().removeAll(
        Player.COMMAND_SET_SPEED_AND_PITCH, Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS,
        Player.COMMAND_SET_DEVICE_VOLUME, Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
        Player.COMMAND_ADJUST_DEVICE_VOLUME, Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
        Player.COMMAND_SET_AUDIO_ATTRIBUTES, Player.COMMAND_GET_TEXT, Player.COMMAND_SET_PLAYLIST_METADATA,
    ).build()

    override fun getState(): State {
        val current = items.getOrNull(index)
        val known = snap.takeIf { current != null && tracks[it.track] === current && !pending }
        val builder = State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (items.isEmpty() && playbackState != Player.STATE_ENDED) Player.STATE_IDLE else playbackState)
            .setRepeatMode(repeat).setShuffleModeEnabled(shuffle).setVolume(volume)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build())
            .setPlaylist(items.map { item ->
                val duration = if (item === current) known?.durationMs ?: 0 else 0
                MediaItemData.Builder(item).setMediaItem(item.media).setIsSeekable(true)
                    .setDurationUs(if (duration > 0) duration * 1000 else C.TIME_UNSET).build()
            })
            .setCurrentMediaItemIndex(if (items.isEmpty()) C.INDEX_UNSET else index)
            .setContentPositionMs { position(known) }
            .setPlayerError(error)
            .setVideoSize(videoSize)
        if (autoTransition) {
            autoTransition = false
            builder.setPositionDiscontinuity(Player.DISCONTINUITY_REASON_AUTO_TRANSITION, 0)
        }
        return builder.build()
    }

    private fun position(known: Snap?): Long {
        if (known == null) return pendingPositionMs
        val moving = if (known.playing && !known.buffering) SystemClock.elapsedRealtime() - known.atRealtime else 0
        val at = known.positionMs + moving
        return if (known.durationMs > 0) at.coerceAtMost(known.durationMs) else at
    }

    // ── Órdenes de la sesión (hilo principal) ──

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        items = mediaItems.map(::Item)
        index = if (startIndex == C.INDEX_UNSET) 0 else startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        error = null
        if (items.isEmpty()) { stopEngine(); playbackState = Player.STATE_ENDED; return Futures.immediateVoidFuture() }
        return loadCurrent(if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs)
    }

    override fun handlePrepare(): ListenableFuture<*> {
        if (items.isEmpty() || loaded === items.getOrNull(index)) return Futures.immediateVoidFuture()
        return loadCurrent(pendingPositionMs)
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) startPlayback() else { this.playWhenReady = false; focus.release(); worker.execute { MotorNative.playerPause(handle) } }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val target = if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0)
        if (mediaItemIndex == C.INDEX_UNSET || items.isEmpty()) return Futures.immediateVoidFuture()
        if (mediaItemIndex == index && loaded === items[index]) {
            pendingPositionMs = target; pending = true
            if (playbackState == Player.STATE_ENDED) playbackState = Player.STATE_BUFFERING
            worker.execute { MotorNative.playerSeek(handle, target); prepareNextOnWorker() }
            return Futures.immediateVoidFuture()
        }
        index = mediaItemIndex.coerceIn(0, items.size - 1)
        return loadCurrent(target)
    }

    override fun handleStop(): ListenableFuture<*> {
        stopEngine()
        playbackState = Player.STATE_IDLE
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        focus.release()
        poll?.cancel(false)
        if (MotorEffects.player === this) MotorEffects.player = null
        worker.execute { MotorNative.playerRelease(handle); handle = 0 }
        worker.shutdown()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
        surface = MotorVideo.surfaceOf(videoOutput)
        val s = surface
        worker.execute { MotorNative.playerVideoSurface(handle, s) }
        return Futures.immediateVoidFuture()
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        if (videoOutput == null || MotorVideo.surfaceOf(videoOutput) == surface) {
            surface = null
            worker.execute { MotorNative.playerVideoSurface(handle, null) }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repeat = repeatMode; refreshNext(); return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        shuffle = shuffleModeEnabled; refreshNext(); return Futures.immediateVoidFuture()
    }

    override fun handleSetVolume(volume: Float): ListenableFuture<*> {
        this.volume = volume.coerceIn(0f, 1f); pushVolume(); return Futures.immediateVoidFuture()
    }

    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        val list = items.toMutableList(); list.addAll(index.coerceIn(0, list.size), mediaItems.map(::Item))
        val wasEmpty = items.isEmpty()
        items = list
        if (wasEmpty) return loadCurrent(0)
        if (index <= this.index) this.index += mediaItems.size
        refreshNext(); return Futures.immediateVoidFuture()
    }

    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val current = items.getOrNull(index)
        val list = items.toMutableList(); val moved = list.subList(fromIndex, toIndex).toList()
        repeat(toIndex - fromIndex) { list.removeAt(fromIndex) }
        list.addAll(newIndex.coerceIn(0, list.size), moved)
        items = list; index = items.indexOfFirst { it === current }.coerceAtLeast(0)
        refreshNext(); return Futures.immediateVoidFuture()
    }

    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        val current = items.getOrNull(index)
        val list = items.toMutableList()
        repeat(toIndex - fromIndex) { list.removeAt(fromIndex) }
        list.addAll(fromIndex, mediaItems.map(::Item))
        items = list
        if (index in fromIndex until toIndex && current != null) {
            // Misma canción con otros datos (por ejemplo, la portada para la notificación): no se interrumpe.
            val replacement = items.getOrNull(index)
            if (replacement != null && replacement.media.mediaId == current.media.mediaId) {
                tracks.entries.filter { it.value === current }.forEach { tracks[it.key] = replacement }
                if (loaded === current) loaded = replacement
                return Futures.immediateVoidFuture()
            }
            return loadCurrent(0)
        }
        refreshNext(); return Futures.immediateVoidFuture()
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val current = items.getOrNull(index)
        val list = items.toMutableList(); repeat(toIndex - fromIndex) { list.removeAt(fromIndex) }
        items = list
        if (items.isEmpty()) { stopEngine(); playbackState = Player.STATE_ENDED; return Futures.immediateVoidFuture() }
        val kept = items.indexOfFirst { it === current }
        if (kept >= 0) { index = kept; refreshNext(); return Futures.immediateVoidFuture() }
        index = fromIndex.coerceAtMost(items.size - 1)
        return loadCurrent(0)
    }

    // ── Motor ──

    private fun startPlayback() {
        if (items.isEmpty()) return
        if (!focus.acquire()) { playWhenReady = false; invalidateState(); return }
        playWhenReady = true
        if (playbackState == Player.STATE_ENDED) { index = 0; loadCurrent(0); return }
        worker.execute {
            if (!MotorNative.playerPlay(handle)) main.post { fail("No se pudo abrir la salida de sonido") }
        }
        startPolling()
        invalidateState()
    }

    /** Pausa que viene del sistema (llamada, auriculares): avisa a la interfaz. */
    private fun pauseFromSystem() {
        if (!playWhenReady) return
        playWhenReady = false
        focus.pausedTransiently()
        worker.execute { MotorNative.playerPause(handle) }
        invalidateState()
    }

    private fun loadCurrent(startMs: Long): ListenableFuture<*> {
        val item = items.getOrNull(index) ?: return Futures.immediateVoidFuture()
        val id = ++counter
        tracks.clear(); tracks[id] = item
        loaded = item; pendingPositionMs = startMs; pending = true
        playbackState = Player.STATE_BUFFERING
        val done = SettableFuture.create<Unit>()
        val uri = item.media.localConfiguration?.uri?.toString() ?: item.media.mediaId
        val play = playWhenReady
        val video = MotorRouting.isVideo(item.media)
        val screen = surface
        worker.execute {
            var size = VideoSize.UNKNOWN
            var problem = ""
            val ok = if (video) {
                val probe = library.original(uri)?.let { MotorVideo.parse(MotorNative.videoProbe(it)) }
                    ?: MotorVideo.Probe(false, error = "no se pudo abrir")
                problem = probe.error
                probe.ok && run {
                    val audio = if (probe.hasAudio) library.original(uri)?.let {
                        MotorNative.playerLoad(handle, id, it, MotorNative.KIND_ORIGINAL, "mp4", startMs) } == true
                        else MotorNative.playerLoadSilence(handle, id, probe.durationMs, startMs)
                    if (!audio) problem = "el sonido de este video no lo lee el motor"
                    audio && library.original(uri)?.let { MotorNative.playerVideoOpen(handle, id, it, startMs) } == true
                }.also { opened ->
                    if (opened) { size = VideoSize(probe.width, probe.height); screen?.let { MotorNative.playerVideoSurface(handle, it) } }
                }
            } else {
                val source = library.open(uri)
                source != null && MotorNative.playerLoad(handle, id, source.fd, source.kind, source.extension, startMs)
            }
            if (ok) { prepareNextOnWorker(); if (play) MotorNative.playerPlay(handle) }
            main.post {
                if (loaded === item) {
                    videoSize = size
                    if (ok) { playbackState = Player.STATE_READY; error = null; startPolling() }
                    else if (video && onUnsupported != null) handOver(startMs, play, problem)
                    else fail("No se pudo abrir «${item.media.mediaMetadata.title ?: uri}»" +
                        if (problem.isNotEmpty()) ": $problem" else "")
                    invalidateState()
                }
                done.set(Unit)
            }
        }
        return done
    }

    /** Pasa la cola al reproductor anterior (video que el motor no puede poner), desde el mismo punto. */
    private fun handOver(positionMs: Long, play: Boolean, reason: String) {
        val queue = items.map { it.media }
        val at = index
        stopEngine()
        items = emptyList(); index = 0; playbackState = Player.STATE_IDLE; videoSize = VideoSize.UNKNOWN
        onUnsupported?.invoke(queue, at, positionMs, play, reason)
    }

    /** Siguiente según repetir y aleatorio (hilo principal). */
    private fun nextIndex(): Int? = when {
        items.isEmpty() -> null
        repeat == Player.REPEAT_MODE_ONE -> index
        shuffle && items.size > 1 -> (items.indices - index).random()
        index + 1 < items.size -> index + 1
        repeat == Player.REPEAT_MODE_ALL -> 0
        else -> null
    }

    private fun refreshNext() = worker.execute { prepareNextOnWorker() }

    /** Prepara la siguiente en el motor para que entre sin silencio. */
    private fun prepareNextOnWorker() {
        val (id, uri) = mainSync {
            if (tracks[nextId] !== loaded) tracks.remove(nextId)
            val next = nextIndex()?.let { items[it] } ?: return@mainSync null
            // Videos: sin encadenar en el motor; cada uno abre su propio decodificador al llegar.
            if (MotorRouting.isVideo(next.media) || loaded?.let { MotorRouting.isVideo(it.media) } == true) return@mainSync null
            val id = ++counter
            tracks[id] = next
            nextId = id
            id to (next.media.localConfiguration?.uri?.toString() ?: next.media.mediaId)
        } ?: run { MotorNative.playerClearNext(handle); return }
        val source = library.open(uri) ?: return
        MotorNative.playerSetNext(handle, id, source.fd, source.kind, source.extension)
    }

    private fun stopEngine() {
        playWhenReady = false; loaded = null; tracks.clear(); pending = false
        focus.release(); poll?.cancel(false); poll = null
        worker.execute { MotorNative.playerStop(handle) }
    }

    private fun fail(message: String) {
        error = PlaybackException(message, null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        playWhenReady = false; playbackState = Player.STATE_IDLE
        focus.release()
        invalidateState()
    }

    private fun pushVolume() {
        val v = volume * if (ducked) DUCK else 1f
        worker.execute { MotorNative.playerVolume(handle, v) }
    }

    private fun startPolling() {
        if (poll != null) return
        poll = worker.scheduleWithFixedDelay({
            val s = MotorNative.playerState(handle) ?: return@scheduleWithFixedDelay
            val now = SystemClock.elapsedRealtime()
            main.post { onSnapshot(Snap(s[0], s[1], s[2], s[3] == 1L, s[4] == 1L, s[5] == 1L, s[6], now)) }
        }, 0, POLL_MS, TimeUnit.MILLISECONDS)
    }

    private fun onSnapshot(s: Snap) {
        val before = snap
        snap = s
        var changed = false
        if (pending && tracks[s.track] === loaded && !s.buffering) { pending = false; changed = true }
        if (s.advanced != lastAdvanced) {
            lastAdvanced = s.advanced
            tracks[s.track]?.let { now ->
                val at = items.indexOfFirst { it === now }
                if (at >= 0) {
                    index = at; loaded = now; autoTransition = true; changed = true
                    tracks.keys.retainAll(setOf(s.track))
                    refreshNext()
                }
            }
        }
        if (s.ended && !before.ended && tracks[s.track] === loaded) {
            val next = nextIndex()
            if (next != null && playWhenReady) {
                index = next; autoTransition = true; loadCurrent(0) // formato distinto: se vuelve a abrir la salida
            } else {
                playbackState = Player.STATE_ENDED; focus.release(); poll?.cancel(false); poll = null
            }
            changed = true
        }
        val ready = if (playbackState == Player.STATE_ENDED || loaded == null) playbackState
            else if (s.buffering) Player.STATE_BUFFERING else Player.STATE_READY
        if (ready != playbackState) { playbackState = ready; changed = true }
        if (changed || s.playing != before.playing || s.durationMs != before.durationMs) invalidateState()
    }

    /** Ejecuta [block] en el hilo del motor con su número (para los efectos). */
    internal fun onEngine(block: (Long) -> Unit) {
        if (!worker.isShutdown) worker.execute { block(handle) }
    }

    /** Ejecuta en el hilo principal y espera el resultado (solo desde [worker]). */
    private fun <T> mainSync(block: () -> T): T {
        val result = SettableFuture.create<T>()
        main.post { result.set(block()) }
        return result.get()
    }

    private companion object {
        const val POLL_MS = 150L
        /** Volumen mientras otra app habla por encima (navegador GPS, avisos). */
        const val DUCK = 0.2f
    }
}
