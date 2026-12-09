package com.zirakusa.stone.nativeapp.playback.motor

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture

/**
 * Chooses the player for each new queue: music and MP4-family videos go to the Rust engine ([MotorPlayer]);
 * other video containers (MKV, WebM, AVI) stay on ExoPlayer for now (`docs/MOTOR-RUST.md`, phase 3).
 * Stone never mixes songs and videos in one queue. [mimeOf] asks Android for an item's type (null if unknown).
 * Media3 resolves the session's player only after this callback's future, so swapping here is safe.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class MotorRouting(
    private val video: Player,
    private val motor: () -> Player?,
    private val onSwitch: (Player) -> Unit,
    private val mimeOf: (MediaItem) -> String? = { null },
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
        val videos = items.filter(::isVideo)
        if (videos.isEmpty()) return engine
        return if (videos.size == items.size && videos.all { MotorVideo.motorCanTry(mimeOf(it), uriOf(it)) }) engine else video
    }

    companion object {
        /** A video item: marked as such by the view model, or a MediaStore video URI (restored queues). */
        fun isVideo(item: MediaItem): Boolean {
            if (item.mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_VIDEO) return true
            return isVideoUri(uriOf(item), item.localConfiguration?.mimeType)
        }

        private fun uriOf(item: MediaItem) = item.localConfiguration?.uri?.toString() ?: item.mediaId

        fun isVideoUri(uri: String, mimeType: String? = null): Boolean =
            mimeType?.startsWith("video/") == true || "/video/" in uri ||
                VIDEO_EXTENSIONS.any { uri.lowercase().substringBefore('?').endsWith(".$it") }

        private val VIDEO_EXTENSIONS = listOf("mp4", "mkv", "webm", "3gp", "mov", "avi")
    }
}
