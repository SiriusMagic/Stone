package com.zirakusa.stone.nativeapp.feature.player.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.playback.engine.VideoSize

/** How the video is fitted inside its available bounds. */
enum class VideoScale(val key: String) {
    /** Resolve to zoom for horizontal sources and fit for vertical sources. */
    AUTO("auto"),
    FIT("fit"),
    ZOOM("zoom"),
    FILL("fill"),
    /** The picture forced to 16:9 (or 4:3), whole on screen with bands: for videos stored with the wrong shape. */
    WIDE("16:9"),
    CLASSIC("4:3");

    val resizeMode: Int
        get() = when (this) {
            AUTO, FIT -> StoneVideoView.RESIZE_MODE_FIT
            ZOOM -> StoneVideoView.RESIZE_MODE_ZOOM
            FILL -> StoneVideoView.RESIZE_MODE_FILL
            WIDE -> StoneVideoView.RESIZE_MODE_16_9
            CLASSIC -> StoneVideoView.RESIZE_MODE_4_3
        }

    /** Width ÷ height forced by this scale, or null when the video's own shape is kept. */
    val forcedRatio: Float?
        get() = when (this) {
            WIDE -> 16f / 9f
            CLASSIC -> 4f / 3f
            else -> null
        }

    fun resolve(sourceWidth: Int, sourceHeight: Int, horizontalFallback: Boolean): VideoScale {
        if (this != AUTO) return this
        if (sourceWidth > 0 && sourceHeight > 0) return if (sourceWidth > sourceHeight) ZOOM else FIT
        return if (horizontalFallback) ZOOM else FIT
    }

    fun next(): VideoScale = when (this) {
        AUTO, FIT -> ZOOM
        ZOOM -> FILL
        FILL -> WIDE
        WIDE -> CLASSIC
        CLASSIC -> FIT
    }

    companion object {
        fun fromKey(value: String?): VideoScale = entries.firstOrNull { it.key == value } ?: AUTO
    }
}
/** Updates automatic framing when the engine reports the actual source dimensions. */
@Composable
internal fun rememberResolvedVideoScale(player: StonePlayer?, requested: VideoScale,
    horizontalFallback: Boolean, key: Any?): VideoScale {
    var dimensions by remember(player, key) { mutableStateOf(0 to 0) }
    DisposableEffect(player, key) {
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : StonePlayer.Listener {
                override fun onVideoSizeChanged(size: VideoSize) {
                    dimensions = size.width to size.height
                }
            }
            dimensions = player.videoSize.width to player.videoSize.height
            player.addListener(listener)
            onDispose { player.removeListener(listener) }
        }
    }
    return requested.resolve(dimensions.first, dimensions.second, horizontalFallback)
}
