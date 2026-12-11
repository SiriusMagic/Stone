package com.zirakusa.stone.nativeapp.data.library.convert

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Mantiene viva una pasada de [Mmpt2Converter] aunque la persona salga de Stone o apague la pantalla: servicio en
 * primer plano con la notificación de progreso («Convirtiendo 3 de 12») y «Detener». Sin él, Android congela Stone
 * en segundo plano y la conversión solo avanza con la app abierta. Android 15+ lo trata como «procesamiento de
 * medios»; antes, como «sincronización de datos». El trabajo lo hace [Mmpt2Converter]; aquí solo se acompaña.
 */
class ConvertService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { Mmpt2Converter.stop(); return START_NOT_STICKY }
        if (watching) return START_NOT_STICKY
        if (!Mmpt2Converter.state.value.running) { stopSelf(); return START_NOT_STICKY }
        // Si Android niega el primer plano, la pasada sigue igual mientras Stone esté abierta.
        runCatching {
            val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            ServiceCompat.startForeground(this, ID, notification(Mmpt2Converter.state.value), type)
        }.onFailure { android.util.Log.w("StoneConvert", "sin primer plano", it) }
        // La pantalla apagada no debe dormir la CPU a mitad de una canción.
        wakeLock = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "stone:convertidor")
            ?.apply { setReferenceCounted(false); acquire(WAKE_LIMIT_MS) }
        watching = true
        scope.launch {
            Mmpt2Converter.state.collect { state -> if (state.running) post(ID, notification(state)) }
        }
        scope.launch {
            val done = Mmpt2Converter.state.first { !it.running }
            ServiceCompat.stopForeground(this@ConvertService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            if (done.message.isNotEmpty()) post(ID + 1, finished(done.message))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        scope.cancel()
        super.onDestroy()
    }

    private fun channel() {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.conv_menu), NotificationManager.IMPORTANCE_LOW))
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(state: Mmpt2Converter.Progress): Notification {
        channel()
        val stop = PendingIntent.getService(this, 1, Intent(this, ConvertService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE)
        val fraction = if (state.total > 0) ((state.index - 1).coerceAtLeast(0) + state.file) / state.total else 0f
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_new_media)
            .setContentTitle(if (state.total > 0) getString(R.string.conv_progress, state.index, state.total, state.current)
                else getString(R.string.conv_menu))
            .setProgress(1000, (fraction * 1000).toInt(), state.total == 0)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(openApp())
            .addAction(0, getString(R.string.conv_stop), stop)
            .build()
    }

    /** El resumen («Listo: 12 convertidos…»), para quien no estaba mirando. Se puede quitar. */
    private fun finished(message: String): Notification {
        channel()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_new_media)
            .setContentTitle(getString(R.string.conv_menu))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openApp()).setAutoCancel(true).build()
    }

    private fun post(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        runCatching { NotificationManagerCompat.from(this).notify(id, notification) }
    }

    companion object {
        private const val CHANNEL = "converter"
        private const val ID = 4110
        private const val ACTION_STOP = "com.zirakusa.stone.convert.STOP"
        /** Tope del bloqueo de suspensión: de sobra para una carpeta grande; se suelta antes al terminar. */
        private const val WAKE_LIMIT_MS = 6L * 60 * 60 * 1000

        /** Acompaña la pasada que acaba de empezar. Si Android no deja arrancar el servicio, convierte igual con Stone abierta. */
        fun follow(context: Context) {
            val intent = Intent(context, ConvertService::class.java)
            runCatching { context.startService(intent) }
                .recoverCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
