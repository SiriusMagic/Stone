package com.zirakusa.stone.nativeapp.playback.together

import android.content.Context
import com.zirakusa.stone.nativeapp.motor.MotorNative
import com.zirakusa.stone.nativeapp.playback.StonePlaybackService
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import com.zirakusa.stone.nativeapp.playback.motor.MotorEffects
import com.zirakusa.stone.nativeapp.playback.motor.MotorFocus
import com.zirakusa.stone.nativeapp.playback.motor.MotorPlayer
import com.zirakusa.stone.nativeapp.playback.motor.MotorVideo
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Lo que suena en el anfitrión. [atUs] null: aún no se sabe a qué hora se oye. */
internal data class HostNow(val media: StoneMedia?, val playing: Boolean, val positionUs: Long, val atUs: Long?, val durationMs: Long = 0)

/** El reproductor de siempre, visto desde «Escuchar juntos». */
internal interface HostPlayer {
    fun start(adjustMs: Int, side: Int)
    fun upcoming(max: Int): List<StoneMedia>
    fun now(done: (HostNow) -> Unit)
    /** Pone la canción de un invitado detrás de la que suena y de las que ya pusieron otros. */
    fun add(media: StoneMedia)
    fun adjust(ms: Int)
    /** 0 los dos lados del estéreo, 1 izquierdo, 2 derecho. */
    fun side(side: Int)
    /** Todo como antes: sin canciones prestadas y a la velocidad elegida. */
    fun stop()

    companion object {
        private const val PREFIX = "juntos:"
        fun idOf(key: String) = PREFIX + key
        fun isGuests(media: StoneMedia) = media.mediaId.startsWith(PREFIX)
        fun isVideo(media: StoneMedia) = media.isVideo || MotorVideo.isVideoUri(media.uri)
    }
}

internal class StoneHostPlayer : HostPlayer {
    private val player get() = StonePlaybackService.currentPlayer() as? MotorPlayer
    private var adjustUs = 0L
    private var side = 0
    /** El servicio puede volver a nacer con otro reproductor a mitad. */
    private var known: MotorPlayer? = null

    private fun ready(): MotorPlayer? = player?.also { if (it !== known) { known = it; it.together(true, adjustUs, side) } }

    override fun start(adjustMs: Int, side: Int) { MotorEffects.together = true; this.side = side; adjust(adjustMs) }
    override fun side(side: Int) { this.side = side; known = null; ready() }
    override fun adjust(ms: Int) { adjustUs = ms * 1000L; known = null; ready() }
    override fun upcoming(max: Int) = ready()?.upcoming(max).orEmpty()

    override fun now(done: (HostNow) -> Unit) {
        val p = ready() ?: return done(HostNow(null, false, 0, null))
        if (!p.playWhenReady) return done(HostNow(p.currentMediaItem, false, p.currentPosition * 1000, null, p.duration))
        p.heard { media, heard -> done(HostNow(media, true, heard?.get(1) ?: 0, heard?.get(2), if (media == p.currentMediaItem) p.duration else 0)) }
    }

    override fun add(media: StoneMedia) {
        val p = ready() ?: return
        var at = p.currentMediaItemIndex + 1
        while (at < p.mediaItemCount && HostPlayer.isGuests(p.getMediaItemAt(at))) at++
        p.addMediaItems(at, listOf(media))
    }

    override fun stop() {
        MotorEffects.together = false
        val p = player ?: return
        p.together(false, 0, 0)
        for (i in p.mediaItemCount - 1 downTo 0) if (HostPlayer.isGuests(p.getMediaItemAt(i))) p.removeMediaItem(i)
    }
}

/** El sonido de un invitado: un motor aparte que solo sigue al anfitrión. El reproductor de la persona queda en pausa. */
internal interface GuestPlayer {
    fun start(group: Long, dir: File, adjustMs: Int, side: Int)
    fun beat()
    fun adjust(ms: Int)
    fun side(side: Int)
    /** Pausa o vuelve en este teléfono; el grupo sigue. */
    fun pause(on: Boolean)
    fun stop()
}

internal class MotorGuestPlayer(context: Context, private val onPaused: (Boolean) -> Unit) : GuestPlayer {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "stone-juntos") }
    private val focus = MotorFocus(context, onPause = { silence(true) }, onResume = { pause(false) },
        onDuck = { low -> engine { MotorNative.playerVolume(handle, if (low) .2f else 1f) } })
    private var handle = 0L // solo en worker
    private var group = 0L
    private var dir = ""
    @Volatile private var muted = false
    /** Un paso que tarda (abrir una canción) no deja una cola de pasos detrás. */
    private val busy = AtomicBoolean()

    private fun engine(block: () -> Unit) {
        if (!worker.isShutdown) worker.execute { if (MotorNative.available) runCatching(block) }
    }

    private fun silence(on: Boolean) { muted = on; if (on) focus.pausedTransiently(); onPaused(on) }

    override fun start(group: Long, dir: File, adjustMs: Int, side: Int) {
        this.group = group; this.dir = dir.path
        StonePlaybackService.currentPlayer()?.pause()
        engine { handle = MotorNative.playerCreate(); MotorEffects.apply(handle); MotorNative.playerSpeed(handle, 1f) }
        adjust(adjustMs); side(side); pause(false)
    }

    override fun beat() {
        if (!busy.compareAndSet(false, true)) return
        val quiet = muted
        engine { try { MotorNative.playerFollow(handle, group, dir, quiet, System.nanoTime() / 1000) } finally { busy.set(false) } }
        if (!MotorNative.available) busy.set(false)
    }

    override fun adjust(ms: Int) = engine { MotorNative.playerTogether(handle, true, ms * 1000L) }
    override fun side(side: Int) = engine { MotorNative.playerSide(handle, side) }

    override fun pause(on: Boolean) {
        if (on) { focus.release(); silence(true) } else silence(!focus.acquire())
    }

    override fun stop() {
        focus.release()
        engine { MotorNative.playerRelease(handle); handle = 0 }
        worker.shutdown()
    }
}
