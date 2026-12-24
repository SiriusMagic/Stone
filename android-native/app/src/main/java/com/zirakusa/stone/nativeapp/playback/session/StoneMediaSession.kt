package com.zirakusa.stone.nativeapp.playback.session

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import androidx.core.app.ServiceCompat
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.playback.engine.StoneMedia
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer

/**
 * La cara de Stone hacia el sistema, sin Media3: la sesión multimedia de Android (auriculares, Bluetooth, coche,
 * pantalla de bloqueo, Ajustes rápidos) y la notificación de reproducción. Mientras suena, el servicio está en
 * primer plano; en pausa la notificación queda (se puede quitar) y sin cola desaparece.
 */
class StoneMediaSession(private val service: Service, private val player: StonePlayer, openApp: PendingIntent) {
    private val session = MediaSession(service, "Stone")
    private val notifications = service.getSystemService(NotificationManager::class.java)
    private var foreground = false
    private var artFor: StoneMedia? = null
    private var art: Bitmap? = null

    private val listener = object : StonePlayer.Listener {
        override fun onEvents(player: StonePlayer, events: StonePlayer.Events) = update()
    }

    init {
        session.setSessionActivity(openApp)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { player.prepare(); player.play() }
            override fun onPause() = player.pause()
            override fun onStop() { player.pause(); player.seekTo(0) }
            override fun onSkipToNext() = player.seekToNext()
            override fun onSkipToPrevious() = player.seekToPrevious()
            override fun onSeekTo(pos: Long) = player.seekTo(pos)
            override fun onSkipToQueueItem(id: Long) = player.seekToDefaultPosition(id.toInt())
        })
        player.addListener(listener)
        update()
    }

    val token: MediaSession.Token get() = session.sessionToken

    /** Botones de la notificación (llegan al servicio como acciones). */
    fun handle(action: String?): Boolean {
        when (action) {
            ACTION_TOGGLE -> if (player.isPlaying) player.pause() else { player.prepare(); player.play() }
            ACTION_NEXT -> player.seekToNext()
            ACTION_PREVIOUS -> player.seekToPrevious()
            ACTION_DISMISS -> { player.pause(); notifications?.cancel(ID) }
            else -> return false
        }
        return true
    }

    fun release() {
        player.removeListener(listener)
        stopForeground(remove = true)
        session.release()
    }

    private fun update() {
        val item = player.currentMediaItem
        val playing = player.isPlaying
        val state = when {
            player.playerError != null -> PlaybackState.STATE_ERROR
            playing -> PlaybackState.STATE_PLAYING
            player.playbackState == StonePlayer.STATE_BUFFERING && player.playWhenReady -> PlaybackState.STATE_BUFFERING
            item == null -> PlaybackState.STATE_NONE
            else -> PlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)
            .setState(state, player.currentPosition.coerceAtLeast(0), if (playing) 1f else 0f)
            .setActiveQueueItemId(player.currentMediaItemIndex.toLong())
            .also { b -> player.playerError?.let { b.setErrorMessage(it) } }
            .build())
        if (item == null) { session.isActive = false; stopForeground(remove = true); return }
        if (item !== artFor) { artFor = item; art = item.artworkData?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() } }
        session.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, item.mediaId)
            .putString(MediaMetadata.METADATA_KEY_TITLE, item.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, item.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, item.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, player.duration.coerceAtLeast(0))
            .also { b -> art?.let { b.putBitmap(MediaMetadata.METADATA_KEY_ART, it) } }
            .build())
        session.isActive = true
        val notification = notification(item, playing)
        if (playing) startForeground(notification)
        else {
            stopForeground(remove = false)
            runCatching { notifications?.notify(ID, notification) }
        }
    }

    private fun startForeground(notification: Notification) {
        if (!foreground) runCatching { service.startService(Intent(service, service.javaClass)) }
        foreground = runCatching {
            ServiceCompat.startForeground(service, ID, notification,
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        }.isSuccess
        if (!foreground) runCatching { notifications?.notify(ID, notification) }
    }

    private fun stopForeground(remove: Boolean) {
        if (foreground) {
            ServiceCompat.stopForeground(service, if (remove) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH)
            foreground = false
        }
        if (remove) runCatching { notifications?.cancel(ID) }
    }

    private fun notification(item: StoneMedia, playing: Boolean): Notification {
        notifications?.createNotificationChannel(NotificationChannel(CHANNEL,
            service.words.getString(R.string.playback_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        fun action(icon: Int, title: Int, name: String) = Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(service, icon), service.words.getString(title), intent(name)).build()
        return Notification.Builder(service, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_new_media)
            .setContentTitle(item.title.ifEmpty { item.uri.substringAfterLast('/') })
            .setContentText(item.artist)
            .setSubText(item.album.takeIf { it.isNotEmpty() })
            .setLargeIcon(art)
            .setContentIntent(session.controller.sessionActivity)
            .setDeleteIntent(intent(ACTION_DISMISS))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .setShowWhen(false)
            .addAction(action(R.drawable.ic_notif_previous, R.string.previous, ACTION_PREVIOUS))
            .addAction(if (playing) action(R.drawable.ic_notif_pause, R.string.pause, ACTION_TOGGLE)
                else action(R.drawable.ic_notif_play, R.string.play, ACTION_TOGGLE))
            .addAction(action(R.drawable.ic_notif_next, R.string.next, ACTION_NEXT))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    private fun intent(action: String) = PendingIntent.getService(service, action.hashCode(),
        Intent(service, service.javaClass).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        private const val CHANNEL = "stone_playback"
        private const val ID = 4101
        const val ACTION_TOGGLE = "com.zirakusa.stone.playback.TOGGLE"
        const val ACTION_NEXT = "com.zirakusa.stone.playback.NEXT"
        const val ACTION_PREVIOUS = "com.zirakusa.stone.playback.PREVIOUS"
        const val ACTION_DISMISS = "com.zirakusa.stone.playback.DISMISS"
    }
}
