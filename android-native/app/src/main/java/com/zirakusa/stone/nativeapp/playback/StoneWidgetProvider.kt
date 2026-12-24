package com.zirakusa.stone.nativeapp.playback

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.zirakusa.stone.nativeapp.playback.engine.StonePlayer
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.artwork.ArtworkLoader
import com.zirakusa.stone.nativeapp.data.persistence.PlaybackDataStore
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.feature.player.coverColors
import com.zirakusa.stone.nativeapp.ui.theme.LauncherIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home-screen player (4×2): cover, title, artist and previous / play-pause / next / favourite, on a
 * dark glass card tinted by the cover, with the chosen mascot in the corner. Buttons act on the
 * running playback service; with nothing loaded only play shows, and it opens Stone.
 * [StoneWidgetStripProvider] is the same player as a 4×1 strip; both are drawn here.
 */
open class StoneWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val player = StonePlaybackService.currentPlayer()
        when (intent.action) {
            ACTION_PLAY -> if (player == null || player.mediaItemCount == 0) openApp(context)
                else if (player.isPlaying) player.pause() else { player.prepare(); player.play() }
            ACTION_NEXT -> player?.seekToNext()
            ACTION_PREVIOUS -> player?.seekToPrevious()
            ACTION_FAVORITE -> player?.currentMediaItem?.mediaId?.takeIf { it.isNotEmpty() }
                ?.let { PlaybackDataStore(context).toggleFavorite(it) }
            else -> return
        }
        refresh(context)
    }

    companion object {
        private const val ACTION_PLAY = "com.zirakusa.stone.widget.PLAY"
        private const val ACTION_NEXT = "com.zirakusa.stone.widget.NEXT"
        private const val ACTION_PREVIOUS = "com.zirakusa.stone.widget.PREVIOUS"
        private const val ACTION_FAVORITE = "com.zirakusa.stone.widget.FAVORITE"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        fun component(context: Context) = ComponentName(context, StoneWidgetProvider::class.java)

        /** Redraws every Stone widget with the current song; cheap when none is placed. */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val placed = listOf(component(app) to R.layout.widget_player,
                ComponentName(app, StoneWidgetStripProvider::class.java) to R.layout.widget_strip)
                .mapNotNull { (who, layout) -> runCatching { manager.getAppWidgetIds(who) }.getOrNull()
                    ?.takeIf { it.isNotEmpty() }?.let { it to layout } }
            if (placed.isEmpty()) return
            val player = StonePlaybackService.currentPlayer()
            val item = player?.currentMediaItem
            scope.launch {
                val idle = WidgetLook.idle(player != null, player?.mediaItemCount ?: 0) || item == null
                val current = item?.takeUnless { idle }
                val artwork = current?.let { media ->
                    val source = media.artworkUri.ifEmpty { media.uri }.takeIf { it.isNotEmpty() }
                    source?.let { withContext(Dispatchers.IO) {
                        runCatching { ArtworkLoader.load(app, it, 0L) }.getOrNull()
                    } }
                }
                val (cover, tone) = withContext(Dispatchers.Default) {
                    artwork?.let { runCatching { WidgetLook.roundedCover(it) to coverColors(it).top }.getOrNull() } ?: (null to null)
                }
                val store = runCatching { StoneSettingsStore(app) }.getOrNull()
                val accent = WidgetLook.accent(store?.look("accent", "gold") ?: "gold", store?.look("customAccent", "").orEmpty())
                val mascot = runCatching { LauncherIcon.enabled(app) }.getOrDefault(LauncherIcon.PENGUIN)
                val favorite = current?.mediaId?.let { PlaybackDataStore(app).isFavorite(it) } == true
                placed.forEach { (ids, layout) -> val views = RemoteViews(app.packageName, layout).apply {
                    // Dark glass card, tinted by the cover; 1 dp border from the layout.
                    setInt(R.id.widget_bg, "setColorFilter", WidgetLook.card(tone))
                    setInt(R.id.widget_bg, "setImageAlpha", WidgetLook.CARD_ALPHA)
                    setImageViewResource(R.id.widget_mascot, mascot.drawable)
                    setTextViewText(R.id.widget_title, current?.title?.takeIf { it.isNotEmpty() } ?: app.words.getString(R.string.app_name))
                    setTextViewText(R.id.widget_artist, if (current == null) app.words.getString(R.string.widget_idle)
                        else current.artist)
                    if (cover != null) setImageViewBitmap(R.id.widget_cover, cover)
                    else setImageViewResource(R.id.widget_cover, R.drawable.ic_stat_new_media)
                    // Play/pause in a circle of Stone's accent, icon in dark ink.
                    setInt(R.id.widget_play_circle, "setColorFilter", accent)
                    setInt(R.id.widget_play, "setColorFilter", WidgetLook.OnAccent)
                    val playing = !idle && player.isPlaying == true
                    setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
                    setContentDescription(R.id.widget_play, app.words.getString(if (playing) R.string.pause else R.string.play))
                    // Idle: one play button that opens Stone; nothing that would do nothing.
                    val controls = if (idle) android.view.View.GONE else android.view.View.VISIBLE
                    setViewVisibility(R.id.widget_prev, controls)
                    setViewVisibility(R.id.widget_next, controls)
                    setViewVisibility(R.id.widget_favorite, controls)
                    setImageViewResource(R.id.widget_favorite, if (favorite) R.drawable.ic_widget_heart_on else R.drawable.ic_widget_heart)
                    setOnClickPendingIntent(R.id.widget_play, if (idle) openIntent(app) else action(app, ACTION_PLAY, 1))
                    setOnClickPendingIntent(R.id.widget_next, action(app, ACTION_NEXT, 2))
                    setOnClickPendingIntent(R.id.widget_prev, action(app, ACTION_PREVIOUS, 3))
                    setOnClickPendingIntent(R.id.widget_favorite, action(app, ACTION_FAVORITE, 4))
                    setOnClickPendingIntent(R.id.widget_cover, openIntent(app))
                    setOnClickPendingIntent(R.id.widget_title, openIntent(app))
                }
                runCatching { manager.updateAppWidget(ids, views) } }
            }
        }

        private fun action(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(context, code,
            Intent(context, StoneWidgetProvider::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        private fun openIntent(context: Context) = PendingIntent.getActivity(context, 10,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)

        private fun openApp(context: Context) = runCatching { openIntent(context).send() }

        /** Player listener that keeps placed widgets in sync. */
        fun listener(context: Context) = object : StonePlayer.Listener {
            override fun onEvents(player: StonePlayer, events: StonePlayer.Events) {
                if (events.containsAny(StonePlayer.EVENT_IS_PLAYING_CHANGED, StonePlayer.EVENT_MEDIA_ITEM_TRANSITION,
                        StonePlayer.EVENT_MEDIA_METADATA_CHANGED)) refresh(context)
            }
        }
    }
}
