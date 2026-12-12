package com.zirakusa.stone.nativeapp.data.library.convert

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.net.toUri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.zirakusa.stone.core.MotorStatus
import com.zirakusa.stone.core.MotorSync
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Convierte la biblioteca en segundo plano, con una notificación de progreso, aunque la persona salga de Stone.
 * Android 15+ lo trata como «procesamiento de medios»; antes, como «sincronización de datos».
 */
class ConversionService : Service() {
    // Un error en la conversión nunca cierra Stone: se anota y el servicio se detiene.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e ->
        LibraryConverter.publish(LibraryConverter.state.value.copy(phase = ConversionState.Phase.FAILED,
            error = e.message.orEmpty()))
        stopSelf()
    })
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) { LibraryConverter.cancel(); return START_NOT_STICKY }
        if (work?.isActive == true) return START_NOT_STICKY
        // Si Android niega la notificación de primer plano, se convierte igual mientras Stone está abierta.
        val foreground = runCatching { startForegroundCompat(notification(LibraryConverter.state.value)) }
        foreground.exceptionOrNull()?.let { android.util.Log.w("StoneMotor", "sin primer plano", it) }
        val store = StoneSettingsStore(applicationContext)
        val folder = store.motorFolder().takeIf { it.isNotEmpty() } ?: run {
            LibraryConverter.publish(ConversionState(ConversionState.Phase.FAILED, error = getString(R.string.motor_pick_folder)))
            stopSelf(); return START_NOT_STICKY
        }
        val updates = scope.launch {
            LibraryConverter.state.collectLatest { state ->
                runCatching { getSystemService(NotificationManager::class.java)?.notify(ID, notification(state)) }
            }
        }
        work = scope.launch {
            val songs = LibraryRepository(applicationContext).cached().songs.ifEmpty { pendingSongs }
            LibraryConverter(applicationContext).run(folder.toUri(), store.motorQuality(), songs)
            LibraryConverter.state.value.let { done ->
                if (done.phase == ConversionState.Phase.FINISHED &&
                    MotorStatus.complete(done.done, done.total, done.failed, done.converted))
                    store.setMotorSignature(MotorSync.signature(songs))
            }
            // Si la persona ya cargó la carpeta en la biblioteca, lo recién convertido aparece solo.
            MotorSongs(applicationContext).let { if (it.loaded) it.load(songs.map { song -> song.uri }) }
            updates.cancel()
            ServiceCompat.stopForeground(this@ConversionService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            outcome(LibraryConverter.state.value)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { LibraryConverter.cancel(); scope.cancel(); super.onDestroy() }

    /** Al terminar con un error o con canciones que fallaron, lo deja dicho en una notificación (se puede quitar). */
    private fun outcome(state: ConversionState) {
        val text = when {
            state.phase == ConversionState.Phase.FAILED -> getString(R.string.motor_status_failed) + ": " +
                state.error.ifBlank { getString(R.string.motor_error_unknown) }
            state.phase == ConversionState.Phase.FINISHED && state.failed == 0 && state.empty ->
                emptyReason(this, state)
            state.phase == ConversionState.Phase.FINISHED && state.failed > 0 ->
                getString(R.string.motor_status_problems, state.failed) +
                    (state.problems.lastOrNull()?.let { " · ${it.title}: ${it.reason}" } ?: "")
            else -> return
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(ID + 1, NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_new_media).setContentTitle(getString(R.string.motor_folder))
                .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            else if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, ID, notification, type)
    }

    private fun notification(state: ConversionState): android.app.Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.motor_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 1, Intent(this, ConversionService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_new_media)
            .setContentTitle(getString(if (state.phase == ConversionState.Phase.COMPRESSING) R.string.motor_compressing_count
                else R.string.motor_converting_count, state.done, state.total))
            .setContentText(state.title)
            .setProgress(1000, (state.progress * 1000).toInt(), state.phase == ConversionState.Phase.INDEXING)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.motor_pause), cancel)
            .build()
    }

    companion object {
        private const val CHANNEL = "motor_conversion"
        private const val ID = 4107
        private const val ACTION_CANCEL = "com.zirakusa.stone.motor.CANCEL"

        /** Canciones que ve la pantalla, por si la caché de la biblioteca aún está vacía. */
        @Volatile internal var pendingSongs: List<com.zirakusa.stone.core.Song> = emptyList()

        /**
         * Empieza (o continúa) la conversión de lo que falte. Con Stone abierta basta un servicio normal (que luego
         * pide primer plano); desde segundo plano, uno de primer plano. Si Android no deja ninguno, se dice.
         */
        fun start(context: Context, songs: List<com.zirakusa.stone.core.Song> = emptyList()) {
            if (songs.isNotEmpty()) pendingSongs = songs
            if (!LibraryConverter.state.value.running)
                LibraryConverter.publish(ConversionState(ConversionState.Phase.INDEXING, title = context.getString(R.string.motor_indexing)))
            val intent = Intent(context, ConversionService::class.java)
            val started = runCatching { context.startService(intent) }.isSuccess ||
                runCatching { ContextCompat.startForegroundService(context, intent) }.isSuccess
            if (!started) LibraryConverter.publish(ConversionState(ConversionState.Phase.FAILED,
                error = context.getString(R.string.motor_error_start)))
        }

        /** Por qué no se convirtió nada: sin canciones, formatos que aún no lee o archivos que no se pudieron abrir. */
        fun emptyReason(context: Context, state: ConversionState): String = when {
            state.seen == 0 -> context.getString(R.string.motor_empty_no_music)
            state.unsupportedCount > 0 -> context.resources.getQuantityString(R.plurals.motor_empty_unsupported, state.unsupportedCount, state.unsupportedCount,
                state.unsupported.take(3).joinToString(", "))
            else -> context.resources.getQuantityString(R.plurals.motor_empty_unreadable, state.seen, state.seen)
        }

        fun pause(context: Context) {
            if (LibraryConverter.state.value.running) context.startService(
                Intent(context, ConversionService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
