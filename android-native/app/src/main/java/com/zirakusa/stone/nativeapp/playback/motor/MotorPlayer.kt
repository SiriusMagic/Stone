package com.zirakusa.stone.nativeapp.playback.motor

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.MotorLibrary
import com.zirakusa.stone.nativeapp.motor.MotorErrors
import com.zirakusa.stone.nativeapp.motor.MotorNative
import com.zirakusa.stone.nativeapp.playback.control.AudioMode
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.Companion.STATE_BUFFERING
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.Companion.STATE_ENDED
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.Companion.STATE_IDLE
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer.Companion.STATE_READY
import com.zirakusa.stone.nativeapp.playback.engine.VideoSize
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * El único reproductor de Stone: todo el sonido lo procesa y entrega el motor Rust ([MotorNative]). Los `.mmpt2` y
 * `.mmpt5` los decodifica él; los demás formatos los decodifica Android y el motor recibe el PCM, así que efectos,
 * cola y controles son los mismos. El video va siempre al compás del reloj del motor. Sin Media3.
 *
 * Hilos: la cola y el estado viven en el hilo principal (ahí llegan los avisos); todas las llamadas a Rust van por
 * un único hilo propio ([worker]), que también pregunta el estado del motor cada [POLL_MS].
 */
class MotorPlayer(context: Context) : StonePlayer {
    /** Una entrada de la cola; su identidad distingue dos veces la misma canción. */
    private class Item(val media: StoneMedia)

    private data class Snap(val track: Long = -1, val positionMs: Long = 0, val durationMs: Long = 0,
        val playing: Boolean = false, val buffering: Boolean = false, val ended: Boolean = false,
        val advanced: Long = 0, val atRealtime: Long = 0)

    /** Lo que ve la app, para saber qué avisar. */
    private data class Seen(val playing: Boolean, val item: Item?, val state: Int, val size: VideoSize,
        val count: Int, val repeat: Int, val error: String?, val duration: Long)

    /** Textos de los avisos, en el idioma elegido ahora. Usa la app y no el servicio: [MotorEffects] tiene al reproductor en un campo estático. */
    private val currentWords: () -> android.content.res.Resources = context.applicationContext.let { app -> { app.words } }
    private val resources get() = currentWords()
    private val library = MotorLibrary(context)
    private val loudness = LoudnessStore(context)
    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "stone-motor-player") }
    private val main = Handler(Looper.getMainLooper())
    private val focus = MotorFocus(context, onPause = { pauseFromSystem() }, onResume = { startPlayback() },
        onDuck = { ducked = it; pushVolume() })
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<StonePlayer.Listener>()
    private var handle = 0L // solo en worker
    /** Solo en worker: el video abierto lo pinta el motor (`.mmpt5`) y no un decodificador del teléfono. */
    private var paintsMotor = false
    /** Solo en worker: superficie donde ya pintó el motor; Android no deja que un decodificador la use después. */
    private var spent: Surface? = null
    private var poll: ScheduledFuture<*>? = null

    // Estado (hilo principal).
    private var items = listOf<Item>()
    private var index = 0
    private var wantPlay = false
    private var state = STATE_IDLE
    private var repeat = StonePlayer.REPEAT_MODE_OFF
    private var level = 1f
    private var ducked = false
    private var error: String? = null
    /** Canciones rotas saltadas seguidas; si todas fallan, se para con el error. */
    private var skipped = 0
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
    private var transitionReason = StonePlayer.TRANSITION_PLAYLIST
    private var size = VideoSize.UNKNOWN
    /** Superficie donde pinta el video (la manda la pantalla). */
    private var surface: Surface? = null
    private var seen = Seen(false, null, STATE_IDLE, VideoSize.UNKNOWN, 0, repeat, null, StonePlayer.TIME_UNSET)

    override var handleAudioFocus = true

    init {
        engine { handle = MotorNative.playerCreate(); MotorEffects.apply(handle) }
        MotorEffects.player = this
    }

    /** En el hilo del motor; si la biblioteca nativa no cargó, no hace nada. Un fallo nunca cierra Stone. */
    private fun engine(block: () -> Unit) {
        if (worker.isShutdown) return
        worker.execute { if (MotorNative.available) runCatching(block) }
    }

    // ── Lo que ve la app ──

    override val mediaItemCount get() = items.size
    override fun getMediaItemAt(index: Int) = items[index].media
    override val currentMediaItem get() = items.getOrNull(index)?.media
    override val currentMediaItemIndex get() = if (items.isEmpty()) -1 else index
    override val playbackState get() = if (items.isEmpty() && state != STATE_ENDED) STATE_IDLE else state
    override val playWhenReady get() = wantPlay
    override val isPlaying get() = wantPlay && playbackState == STATE_READY
    override val videoSize get() = size
    override val playerError get() = error
    override val currentPosition: Long get() = position(known())
    override val duration: Long get() = known()?.durationMs?.takeIf { it > 0 } ?: StonePlayer.TIME_UNSET
    override var repeatMode: Int
        get() = repeat
        set(value) { repeat = value; refreshNext(); changed() }
    override var volume: Float
        get() = level
        set(value) { level = value.coerceIn(0f, 1f); pushVolume() }

    private fun known(): Snap? {
        val current = items.getOrNull(index) ?: return null
        return snap.takeIf { tracks[it.track] === current && !pending }
    }

    private fun position(known: Snap?): Long {
        if (known == null) return pendingPositionMs
        val moving = if (known.playing && !known.buffering) SystemClock.elapsedRealtime() - known.atRealtime else 0
        val at = known.positionMs + moving
        return if (known.durationMs > 0) at.coerceAtMost(known.durationMs) else at
    }

    override fun addListener(listener: StonePlayer.Listener) { listeners += listener }
    override fun removeListener(listener: StonePlayer.Listener) { listeners -= listener }

    /** Compara con lo último que vio la app y avisa de lo que cambió. */
    private fun changed(extra: Int = 0) {
        val now = Seen(isPlaying, items.getOrNull(index), playbackState, size, items.size, repeat, error, duration)
        val before = seen
        seen = now
        var flags = extra
        if (now.playing != before.playing) flags = flags or StonePlayer.EVENT_IS_PLAYING_CHANGED
        if (now.item !== before.item) flags = flags or StonePlayer.EVENT_MEDIA_ITEM_TRANSITION or
            StonePlayer.EVENT_MEDIA_METADATA_CHANGED
        if (now.state != before.state) flags = flags or StonePlayer.EVENT_PLAYBACK_STATE_CHANGED
        if (now.size != before.size) flags = flags or StonePlayer.EVENT_VIDEO_SIZE_CHANGED
        if (now.count != before.count || now.duration != before.duration) flags = flags or StonePlayer.EVENT_TIMELINE_CHANGED
        if (now.repeat != before.repeat) flags = flags or StonePlayer.EVENT_REPEAT_MODE_CHANGED
        if (now.error != before.error && now.error != null) flags = flags or StonePlayer.EVENT_PLAYER_ERROR
        if (flags == 0) return
        val events = StonePlayer.Events(flags)
        listeners.forEach { l ->
            if (events.contains(StonePlayer.EVENT_IS_PLAYING_CHANGED)) l.onIsPlayingChanged(now.playing)
            if (events.contains(StonePlayer.EVENT_MEDIA_ITEM_TRANSITION)) l.onMediaItemTransition(now.item?.media, transitionReason)
            if (events.contains(StonePlayer.EVENT_PLAYBACK_STATE_CHANGED)) l.onPlaybackStateChanged(now.state)
            if (events.contains(StonePlayer.EVENT_VIDEO_SIZE_CHANGED)) l.onVideoSizeChanged(now.size)
            if (events.contains(StonePlayer.EVENT_PLAYER_ERROR)) l.onPlayerError(now.error.orEmpty())
            l.onEvents(this, events)
        }
        transitionReason = StonePlayer.TRANSITION_PLAYLIST
    }

    // ── Órdenes (hilo principal) ──

    override fun setMediaItems(items: List<StoneMedia>, startIndex: Int, startPositionMs: Long) {
        this.items = items.map(::Item)
        index = startIndex.coerceIn(0, (this.items.size - 1).coerceAtLeast(0))
        error = null; skipped = 0
        if (this.items.isEmpty()) { stopEngine(); state = STATE_ENDED; changed(); return }
        loadCurrent(startPositionMs.coerceAtLeast(0))
    }

    override fun prepare() {
        if (items.isEmpty() || loaded === items.getOrNull(index)) return
        loadCurrent(pendingPositionMs)
    }

    override fun play() {
        startPlayback()
        restartPolling()
    }

    override fun pause() {
        wantPlay = false; focus.release(); engine { MotorNative.playerPause(handle) }; changed()
        restartPolling()
    }

    override fun seekTo(positionMs: Long) = seekTo(index, positionMs)

    override fun seekToDefaultPosition(index: Int) = seekTo(index, 0)

    private fun seekTo(target: Int, positionMs: Long) {
        if (items.isEmpty()) return
        val at = positionMs.coerceAtLeast(0)
        if (target == index && loaded === items[index]) {
            pendingPositionMs = at; pending = true
            if (state == STATE_ENDED) state = STATE_BUFFERING
            engine { MotorNative.playerSeek(handle, at); prepareNextOnWorker() }
            changed(StonePlayer.EVENT_POSITION_DISCONTINUITY)
            return
        }
        index = target.coerceIn(0, items.size - 1)
        transitionReason = StonePlayer.TRANSITION_SEEK
        loadCurrent(at)
    }

    override fun hasNextMediaItem() = index + 1 < items.size || (repeat == StonePlayer.REPEAT_MODE_ALL && items.isNotEmpty())

    override fun seekToNext() {
        if (items.isEmpty()) return
        val next = if (index + 1 < items.size) index + 1 else if (repeat == StonePlayer.REPEAT_MODE_ALL) 0 else return
        seekTo(next, 0)
    }

    /** Como en todos los reproductores: pasados 3 s vuelve al principio de la canción; antes, a la anterior. */
    override fun seekToPrevious() {
        if (items.isEmpty()) return
        if (currentPosition > RESTART_MS || (index == 0 && repeat != StonePlayer.REPEAT_MODE_ALL)) { seekTo(index, 0); return }
        seekTo(if (index > 0) index - 1 else items.size - 1, 0)
    }

    override fun stop() { stopEngine(); state = STATE_IDLE; changed() }

    override fun release() {
        focus.release()
        poll?.cancel(false)
        listeners.clear()
        if (MotorEffects.player === this) MotorEffects.player = null
        loudness.release()
        engine { MotorNative.playerRelease(handle); handle = 0 }
        worker.shutdown()
    }

    override fun setVideoSurface(surface: Surface?) {
        if (surface === this.surface) return
        this.surface = surface?.takeIf { it.isValid }
        val s = this.surface
        engine { giveSurface(s) }
    }

    /** Entrega [s] al video abierto; si ya no sirve para él, pide otra a la pantalla ([StonePlayer.Listener.onVideoSurfaceSpent]). */
    private fun giveSurface(s: Surface?) {
        if (s != null && !paintsMotor && s === spent) {
            MotorNative.playerVideoSurface(handle, null)
            main.post { if (surface === s) { surface = null; listeners.forEach { it.onVideoSurfaceSpent() } } }
            return
        }
        if (s != null && paintsMotor) spent = s
        MotorNative.playerVideoSurface(handle, s)
    }

    override fun addMediaItems(index: Int, items: List<StoneMedia>) {
        val list = this.items.toMutableList(); list.addAll(index.coerceIn(0, list.size), items.map(::Item))
        val wasEmpty = this.items.isEmpty()
        this.items = list
        if (wasEmpty) { this.index = 0; loadCurrent(0); return }
        if (index <= this.index) this.index += items.size
        refreshNext(); changed()
    }

    override fun moveMediaItem(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val current = items.getOrNull(index)
        val list = items.toMutableList(); list.add(to, list.removeAt(from))
        items = list; index = items.indexOfFirst { it === current }.coerceAtLeast(0)
        refreshNext(); changed(StonePlayer.EVENT_TIMELINE_CHANGED)
    }

    override fun replaceMediaItem(index: Int, item: StoneMedia) {
        if (index !in items.indices) return
        val old = items[index]
        val replacement = Item(item)
        items = items.toMutableList().also { it[index] = replacement }
        if (old.media.mediaId == item.mediaId) {
            // Misma canción con otros datos (por ejemplo, la portada para la notificación): no se interrumpe.
            tracks.entries.filter { it.value === old }.forEach { tracks[it.key] = replacement }
            if (loaded === old) loaded = replacement
            if (index == this.index) { seen = seen.copy(item = replacement); changed(StonePlayer.EVENT_MEDIA_METADATA_CHANGED) }
            else changed(StonePlayer.EVENT_TIMELINE_CHANGED)
            return
        }
        if (index == this.index) loadCurrent(0) else { refreshNext(); changed(StonePlayer.EVENT_TIMELINE_CHANGED) }
    }

    override fun removeMediaItem(index: Int) {
        if (index !in items.indices) return
        val current = items.getOrNull(this.index)
        items = items.toMutableList().also { it.removeAt(index) }
        if (items.isEmpty()) { stopEngine(); state = STATE_ENDED; changed(); return }
        val kept = items.indexOfFirst { it === current }
        if (kept >= 0) { this.index = kept; refreshNext(); changed(StonePlayer.EVENT_TIMELINE_CHANGED); return }
        this.index = index.coerceAtMost(items.size - 1)
        loadCurrent(0)
    }

    override fun clearMediaItems() = setMediaItems(emptyList(), 0, 0)

    // ── Motor ──

    private fun startPlayback() {
        if (items.isEmpty()) return
        if (handleAudioFocus && !focus.acquire()) { wantPlay = false; changed(); return }
        wantPlay = true
        if (state == STATE_ENDED) { index = 0; loadCurrent(0); return }
        if (loaded !== items.getOrNull(index)) { loadCurrent(pendingPositionMs); return }
        engine { if (!MotorNative.playerPlay(handle)) main.post { fail(resources.getString(R.string.play_error_output)) } }
        startPolling()
        changed()
    }

    /** Pausa que viene del sistema (llamada, auriculares): avisa a la interfaz. */
    private fun pauseFromSystem() {
        if (!wantPlay) return
        wantPlay = false
        focus.pausedTransiently()
        engine { MotorNative.playerPause(handle) }
        changed()
    }

    private fun loadCurrent(startMs: Long) {
        val item = items.getOrNull(index) ?: return
        val id = ++counter
        tracks.clear(); tracks[id] = item
        loaded = item; pendingPositionMs = startMs; pending = true
        state = STATE_BUFFERING
        size = VideoSize.UNKNOWN
        val uri = item.media.uri.ifEmpty { item.media.mediaId }
        val play = wantPlay
        val video = item.media.isVideo || MotorVideo.isVideoUri(uri)
        val screen = surface
        changed()
        if (!MotorNative.available) { fail(resources.getString(R.string.conv_no_engine)); return }
        worker.execute {
            var opened = VideoSize.UNKNOWN
            var problem = ""
            var onlySound = false
            val ok = runCatching {
                val probe = if (!video) null else library.open(uri)?.let { MotorVideo.parse(MotorNative.videoProbe(it.fd, it.offset, it.length)) }
                onlySound = probe?.noVideo == true
                if (probe != null && !probe.ok && !probe.noVideo) { problem = probe.error; return@runCatching false }
                // El sonido es el reloj del video; si el archivo no trae, el motor pone silencio de la misma duración.
                val source = library.open(uri) ?: run { problem = resources.getString(R.string.play_error_missing); return@runCatching false }
                level(id, uri)
                MotorNative.playerLoad(handle, id, source.fd, source.offset, source.length, startMs)?.let { problem = it; return@runCatching false }
                if (probe?.ok != true) return@runCatching true
                val image = library.open(uri) ?: return@runCatching false
                paintsMotor = probe.own
                MotorNative.playerVideoOpen(handle, id, image.fd, image.offset, image.length, startMs).also { done ->
                    if (!done) { problem = MotorErrors.DAMAGED; return@also }
                    opened = VideoSize(probe.width, probe.height)
                    screen?.let(::giveSurface)
                }
            }.getOrElse { problem = it.message.orEmpty(); false }
            if (ok) { runCatching { prepareNextOnWorker() }; if (play) MotorNative.playerPlay(handle) }
            main.post {
                if (loaded !== item) return@post
                size = opened
                if (ok) {
                    state = STATE_READY; error = null; skipped = 0; startPolling(); changed()
                    // Un MP4 o WebM sin imagen es una canción: la pantalla la muestra como tal.
                    if (onlySound) replaceMediaItem(index, item.media.copy(isVideo = false))
                    return@post
                }
                val title = item.media.title.ifEmpty { uri.substringAfterLast('/') }
                val message = resources.getString(R.string.play_error_open, title, MotorErrors.text(resources, problem)).trimEnd(' ', ':')
                // Sonando: una canción que no se puede abrir (borrada, dañada, sin decodificador en este teléfono) se
                // dice y se salta; la música no se para.
                // Se mira ahora: al tocar una canción, la orden de reproducir llega cuando esta ya se estaba abriendo.
                val next = nextIndex()?.takeIf { wantPlay && it != index && skipped < items.size }
                if (next == null) { skipped = 0; fail(message); return@post }
                listeners.forEach { it.onSkipped(message) }
                skipped++; index = next
                transitionReason = StonePlayer.TRANSITION_AUTO
                loadCurrent(0)
            }
        }
    }

    /** Siguiente según repetir (hilo principal). El orden aleatorio ya viene hecho en la cola. */
    private fun nextIndex(): Int? = when {
        items.isEmpty() -> null
        repeat == StonePlayer.REPEAT_MODE_ONE -> index
        index + 1 < items.size -> index + 1
        repeat == StonePlayer.REPEAT_MODE_ALL -> 0
        else -> null
    }

    private fun refreshNext() = engine { prepareNextOnWorker() }

    /** Prepara la siguiente en el motor para que entre sin silencio. */
    private fun prepareNextOnWorker() {
        val (id, uri) = mainSync {
            if (tracks[nextId] !== loaded) tracks.remove(nextId)
            val next = nextIndex()?.let { items[it] } ?: return@mainSync null
            // Videos: sin encadenar en el motor; cada uno abre su propio decodificador al llegar.
            if (next.media.isVideo || loaded?.media?.isVideo == true) return@mainSync null
            val id = ++counter
            tracks[id] = next
            nextId = id
            id to next.media.uri.ifEmpty { next.media.mediaId }
        } ?: run { MotorNative.playerClearNext(handle); return }
        val source = library.open(uri) ?: return
        level(id, uri)
        MotorNative.playerSetNext(handle, id, source.fd, source.offset, source.length)
    }

    /** «Igualar el volumen» (en [worker]): lo ya medido entra desde la primera nota; lo demás se mide aparte y llega sonando. */
    private fun level(id: Long, uri: String) {
        if (!MotorEffects.leveling) return
        fun give(l: Loudness) = MotorNative.playerLevel(handle, id, l.lufs, l.peak)
        loudness.known(uri)?.let(::give) ?: loudness.measure(uri) { l -> engine { if (MotorEffects.leveling) give(l) } }
    }

    /** Se encendió o apagó: vale también para la que suena y la siguiente. */
    fun levelingChanged() {
        val now = tracks.map { (id, item) -> id to item.media.uri.ifEmpty { item.media.mediaId } }
        val on = MotorEffects.leveling
        engine { now.forEach { (id, uri) -> if (on) level(id, uri) else MotorNative.playerLevel(handle, id, 0f, 0f) } }
    }

    private fun stopEngine() {
        wantPlay = false; loaded = null; tracks.clear(); pending = false; size = VideoSize.UNKNOWN
        focus.release(); poll?.cancel(false); poll = null
        engine { MotorNative.playerStop(handle) }
    }

    private fun fail(message: String) {
        error = message
        // Sin cargar: «Reproducir» vuelve a intentarlo (por ejemplo, tras dar el permiso o volver la tarjeta SD).
        loaded = null; tracks.clear(); pending = false
        wantPlay = false; state = STATE_IDLE
        focus.release()
        changed()
    }

    private fun pushVolume() {
        val v = level * if (ducked) DUCK else 1f
        engine { MotorNative.playerVolume(handle, v) }
    }

    /** Modo de energía (Ajustes › Modo de audio): decide cada cuánto se pregunta al motor. */
    @Volatile private var powerMode = AudioMode.BALANCED

    fun setPowerMode(mode: AudioMode) {
        if (powerMode == mode) return
        powerMode = mode
        restartPolling()
    }

    private fun restartPolling() {
        poll?.cancel(false)
        poll = null
        startPolling()
    }

    private fun startPolling() {
        if (poll != null || worker.isShutdown || !MotorNative.available) return
        val interval = PollPolicy.intervalMs(powerMode, wantPlay)
        poll = worker.scheduleWithFixedDelay({
            val s = runCatching { MotorNative.playerState(handle) }.getOrNull() ?: return@scheduleWithFixedDelay
            val now = SystemClock.elapsedRealtime()
            main.post { onSnapshot(Snap(s[0], s[1], s[2], s[3] == 1L, s[4] == 1L, s[5] == 1L, s[6], now)) }
        }, 0, interval, TimeUnit.MILLISECONDS)
    }

    private fun onSnapshot(s: Snap) {
        val before = snap
        snap = s
        var extra = 0
        if (pending && tracks[s.track] === loaded && !s.buffering) pending = false
        if (s.advanced != lastAdvanced) {
            lastAdvanced = s.advanced
            tracks[s.track]?.let { now ->
                val at = items.indexOfFirst { it === now }
                if (at >= 0) {
                    index = at; loaded = now; transitionReason = StonePlayer.TRANSITION_AUTO
                    tracks.keys.retainAll(setOf(s.track))
                    refreshNext()
                }
            }
        }
        if (s.ended && !before.ended && tracks[s.track] === loaded) {
            val next = nextIndex()
            if (next != null && wantPlay) {
                index = next; transitionReason = StonePlayer.TRANSITION_AUTO
                loadCurrent(0) // un video, o una que no se pudo encadenar
                return
            }
            state = STATE_ENDED; wantPlay = false; focus.release(); poll?.cancel(false); poll = null
        }
        if (state != STATE_ENDED && loaded != null) state = if (s.buffering) STATE_BUFFERING else STATE_READY
        if (s.positionMs + 1_000 < before.positionMs && s.track == before.track) extra = StonePlayer.EVENT_POSITION_DISCONTINUITY
        changed(extra)
    }

    // ── «Escuchar juntos» ──

    /** La que suena y las que vienen, según repetir. Hasta [max]. */
    internal fun upcoming(max: Int): List<StoneMedia> {
        if (items.isEmpty()) return emptyList()
        if (repeat == StonePlayer.REPEAT_MODE_ONE) return List(2) { items[index].media }
        val last = if (repeat == StonePlayer.REPEAT_MODE_ALL) index + max - 1 else items.size - 1
        return (index..last.coerceAtMost(index + max - 1)).map { items[it % items.size].media }
    }

    /** Lo que se oye: la canción y `[_, posición, hora]` en µs. Nulos si no suena o no se sabe. Avisa en el hilo principal. */
    internal fun heard(done: (StoneMedia?, LongArray?) -> Unit) {
        engine { MotorNative.playerHeard(handle).let { h -> main.post { done(h?.let { tracks[it[0]]?.media }, h) } } }
    }

    internal fun together(on: Boolean, adjustUs: Long, side: Int) = engine {
        MotorNative.playerTogether(handle, on, adjustUs); MotorNative.playerSide(handle, side)
    }

    /** Ejecuta [block] en el hilo del motor con su número (para los efectos). */
    internal fun onEngine(block: (Long) -> Unit) = engine { block(handle) }

    /** Ejecuta en el hilo principal y espera el resultado (solo desde [worker]). */
    private fun <T> mainSync(block: () -> T): T {
        val result = CompletableFuture<T>()
        main.post { result.complete(runCatching(block).getOrNull()) }
        return result.get()
    }

    private companion object {
        const val RESTART_MS = 3_000L
        /** Volumen mientras otra app habla por encima (navegador GPS, avisos). */
        const val DUCK = 0.2f
    }
}
