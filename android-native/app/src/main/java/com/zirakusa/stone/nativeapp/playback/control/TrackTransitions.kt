package com.zirakusa.stone.nativeapp.playback.control

import android.os.Handler
import android.os.Looper
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer

/**
 * Song-to-song transitions on Stone's single player (no second decoder):
 *
 * - **Sin pausas**: the Rust engine joins consecutive files of the same format without a gap
 *   (the next one is prepared ahead).
 * - **Crossfade**: the volume falls during the last N seconds of a song and rises during the
 *   first N seconds of the next one.
 *
 * Runs only while audio is playing and at least one option is on; video is never touched.
 */
class TrackTransitions(private val player: StonePlayer, private val onFade: (Float) -> Unit) {
    var gapless = true; private set
    var crossfade = false; private set
    var crossfadeMs = 5_000L; private set

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var factor = 1f
    private val tick = object : Runnable {
        override fun run() {
            update()
            if (running) handler.postDelayed(this, TICK_MS)
        }
    }
    private val listener = object : StonePlayer.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = refresh()
        override fun onMediaItemTransition(item: StoneMedia?, reason: Int) = update()
        override fun onEvents(player: StonePlayer, events: StonePlayer.Events) {
            if (events.contains(StonePlayer.EVENT_POSITION_DISCONTINUITY)) update()
        }
    }

    init { player.addListener(listener) }

    fun configure(gapless: Boolean, crossfade: Boolean, crossfadeSeconds: Int) {
        this.gapless = gapless
        this.crossfade = crossfade
        crossfadeMs = crossfadeSeconds.coerceIn(1, 12) * 1_000L
        refresh()
    }

    fun release() {
        stop()
        player.removeListener(listener)
    }

    private fun refresh() {
        val wanted = player.isPlaying && crossfade
        if (wanted && !running) { running = true; handler.post(tick) }
        else if (!wanted && running) stop()
        else update()
    }

    private fun stop() {
        running = false
        handler.removeCallbacks(tick)
        setFactor(1f)
    }

    private fun update() {
        val duration = player.duration
        val position = player.currentPosition
        if (player.currentMediaItem?.isVideo != false || duration == StonePlayer.TIME_UNSET || duration <= 0) {
            setFactor(1f); return
        }
        setFactor(if (crossfade) TransitionMath.fade(position, duration, crossfadeMs, hasFollower()) else 1f)
    }

    /** A song follows when the queue continues or repeats; the last song of the queue just ends. */
    private fun hasFollower() = player.hasNextMediaItem() || player.repeatMode != StonePlayer.REPEAT_MODE_OFF

    private fun setFactor(value: Float) {
        if (factor == value) return
        factor = value
        onFade(value)
    }

    private companion object {
        const val TICK_MS = 100L
    }
}

/** Pure fade curve, kept apart so it can be unit tested. */
object TransitionMath {
    /** Volume multiplier (0..1) at [position] of a song of [duration] with fades of [fadeMs]. */
    fun fade(position: Long, duration: Long, fadeMs: Long, hasFollower: Boolean): Float {
        if (fadeMs <= 0 || duration <= 0) return 1f
        // Never fade more than a third of a short song on each side.
        val window = fadeMs.coerceAtMost(duration / 3).coerceAtLeast(1)
        val fadeIn = (position.toFloat() / window).coerceIn(0f, 1f)
        val fadeOut = if (hasFollower) ((duration - position).toFloat() / window).coerceIn(0f, 1f) else 1f
        // Equal-power curve: sounds even across the change instead of dipping in the middle.
        val linear = minOf(fadeIn, fadeOut)
        return kotlin.math.sin(linear * Math.PI / 2).toFloat()
    }
}
