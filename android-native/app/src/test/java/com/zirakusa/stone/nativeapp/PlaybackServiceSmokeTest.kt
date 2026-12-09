package com.zirakusa.stone.nativeapp

import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import com.zirakusa.stone.nativeapp.playback.StonePlaybackService
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Starts the real playback service (engine + Android media session, no Media3) and drives its queue.
 * The Rust library does not load on the JVM, so the engine reports why it cannot play instead of crashing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackServiceSmokeTest {
    private fun idle() = repeat(20) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)) }

    @Test fun serviceStartsAndDrivesTheQueue() {
        val controller = Robolectric.buildService(StonePlaybackService::class.java).create()
        val player = StonePlaybackService.currentPlayer()
        assertNotNull(player)
        player!!
        val events = mutableListOf<Int>()
        player.addListener(object : StonePlayer.Listener {
            override fun onMediaItemTransition(item: StoneMedia?, reason: Int) { events += reason }
        })
        val songs = listOf(StoneMedia("local:a", "content://fixture/a.mp3", "A", "Artist"),
            StoneMedia("local:b", "content://fixture/b.mp3", "B", "Artist"))
        player.setMediaItems(songs, 0, 0)
        player.prepare(); player.play()
        idle()
        assertEquals("local:a", player.currentMediaItem?.mediaId)
        player.seekToNext()
        idle()
        assertEquals("local:b", player.currentMediaItem?.mediaId)
        assertTrue(events.isNotEmpty())
        // Without the native engine nothing sounds, and the reason is reported (never a crash).
        assertNotNull(player.playerError)
        player.moveMediaItem(1, 0)
        assertEquals(0, player.currentMediaItemIndex)
        player.replaceMediaItem(0, songs[1].copy(artworkData = byteArrayOf(1)))
        assertEquals("local:b", player.currentMediaItem?.mediaId)
        player.removeMediaItem(1)
        assertEquals(1, player.mediaItemCount)
        // The notification buttons reach the service as actions.
        controller.startCommand(0, 1)
        controller.get().onStartCommand(android.content.Intent("com.zirakusa.stone.playback.NEXT"), 0, 2)
        idle()
        player.clearMediaItems()
        idle()
        val notifications = controller.get().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertTrue(shadowOf(notifications).allNotifications.none { it.channelId == "stone_playback" && it.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0 })
        controller.destroy()
    }
}
