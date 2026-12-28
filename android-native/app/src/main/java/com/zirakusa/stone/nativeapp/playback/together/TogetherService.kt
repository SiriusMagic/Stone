package com.zirakusa.stone.nativeapp.playback.together

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.persistence.words
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Mantiene «Escuchar juntos» con la pantalla apagada: la notificación dice con quién, y tiene «Salir». */
class TogetherService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == LEAVE) Together.leave()
        // Android exige la notificación también cuando ya no hay nada que hacer.
        runCatching {
            ServiceCompat.startForeground(this, ID, notification(Together.screen.value),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        }.onFailure { android.util.Log.w("StoneJuntos", "sin primer plano", it) }
        if (!Together.screen.value.active) { close(); return START_NOT_STICKY }
        if (watching) return START_NOT_STICKY
        watching = true
        scope.launch {
            Together.screen.map { Triple(it.active, it.group.phones.size, it.group.now?.title) }.distinctUntilChanged().collect { (active) ->
                if (!active) close()
                else getSystemService(NotificationManager::class.java)?.notify(ID, notification(Together.screen.value))
            }
        }
        return START_NOT_STICKY
    }

    private fun close() { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() }

    /** Quitar Stone de las apps recientes es irse. */
    override fun onTaskRemoved(rootIntent: Intent?) { Together.leave() }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private fun notification(s: TogetherScreen): Notification {
        val words = words
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, words.getString(R.string.together), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val leave = PendingIntent.getService(this, 1, Intent(this, TogetherService::class.java).setAction(LEAVE), PendingIntent.FLAG_IMMUTABLE)
        val phones = s.group.phones.size.coerceAtLeast(1)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_new_media)
            .setContentTitle(words.getQuantityString(R.plurals.together_phones, phones, phones))
            .setContentText(s.group.now?.title ?: words.getString(R.string.together))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true).setContentIntent(open)
            .addAction(0, words.getString(R.string.together_leave), leave).build()
    }

    companion object {
        private const val ID = 7301
        private const val CHANNEL = "stone_together"
        private const val LEAVE = "com.zirakusa.stone.together.LEAVE"
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, TogetherService::class.java)) }
                .onFailure { android.util.Log.w("StoneJuntos", "sin servicio", it) }
        }
    }
}
