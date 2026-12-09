package com.zirakusa.stone.nativeapp.playback.motor

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture

/**
 * Chooses the player for each new queue: music goes to the Rust engine ([MotorPlayer]), video stays on
 * ExoPlayer until phase 3 (`docs/MOTOR-RUST.md`). Stone never mixes songs and videos in one queue.
 * Media3 resolves the session's player only after this callback's future, so swapping here is safe.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class MotorRouting(
    private val video: Player,
    private val motor: () -> Player?,
    private val onSwitch: (Player) -> Unit,
) : MediaSession.Callback {

    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val target = playerFor(mediaItems)
        val current = mediaSession.player
        if (target !== current) {
            current.stop()
            current.clearMediaItems()
            mediaSession.player = target
            onSwitch(target)
        }
        return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
    }

    private fun playerFor(items: List<MediaItem>): Player {
        val engine = motor() ?: return video
        return if (items.any(::isVideo)) video else engine
    }

    companion object {
        /** A video item: marked as such by the view model, or a MediaStore video URI (restored queues). */
        fun isVideo(item: MediaItem): Boolean {
            if (item.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO) return true
            val uri = item.localConfiguration?.uri?.toString() ?: item.mediaId
            return isVideoUri(uri, item.localConfiguration?.mimeType)
        }

        fun isVideoUri(uri: String, mimeType: String? = null): Boolean =
            mimeType?.startsWith("video/") == true || "/video/" in uri ||
                VIDEO_EXTENSIONS.any { uri.lowercase().substringBefore('?').endsWith(".$it") }

        private val VIDEO_EXTENSIONS = listOf("mp4", "mkv", "webm", "3gp", "mov", "avi")
    }
}
