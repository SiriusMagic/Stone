package com.zirakusa.stone.nativeapp.data.library.notifications

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.MainActivity
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.data.library.convert.Mmpt2Converter
import com.zirakusa.stone.nativeapp.data.library.convert.NewMusicRules
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import org.json.JSONArray
import java.util.UUID

/**
 * «Música nueva»: cuando Stone se abre y la carpeta de origen del convertidor tiene originales (MP3, M4A, MP4…) sin
 * convertir que aún no se anunciaron, avisa con una notificación. «Convertir» convierte solo esos archivos, no la
 * carpeta entera. Nada se convierte sin ese toque. Sin herramienta MCP a propósito: convertir escribe archivos y gasta
 * batería, así que lo decide la persona en el teléfono.
 */
object NewMusicOffer {
    private const val CHANNEL = "new_music_convert"
    private const val ID = 4203
    private const val ACTION = "com.zirakusa.stone.action.CONVERT_NEW_MUSIC"
    private const val EXTRA_TOKEN = "token"
    private const val ANNOUNCED = "convert.announced"
    private const val OFFER = "convert.offer"
    private const val TOKEN = "convert.offerToken"

    /** Tras un escaneo de la biblioteca (Stone abierta). Lee carpetas: llamar fuera del hilo principal. */
    fun check(context: Context) {
        val store = StoneSettingsStore(context)
        val source = store.convertSource()
        val destination = store.convertDestination()
        if (source.isEmpty() || destination.isEmpty() || source == destination) return
        if (Mmpt2Converter.state.value.running) return
        val pending = Mmpt2Converter.pending(context, source.toUri(), destination.toUri())
        val fresh = NewMusicRules.toAnnounce(pending, read(store, ANNOUNCED).toSet())
        if (fresh.isNotEmpty() && NewFilesNotifier.canPost(context)) {
            // Se suma a lo que ya se ofreció y sigue sin convertir; un token propio impide que otra app lo dispare.
            val offer = (read(store, OFFER).filter { it in pending } + fresh).distinct()
            val token = UUID.randomUUID().toString()
            store.setText(OFFER, JSONArray(offer).toString())
            store.setText(TOKEN, token)
            post(context, offer, token)
        }
        store.setText(ANNOUNCED, JSONArray(NewMusicRules.remember(pending).toList()).toString())
    }

    /** Desde [MainActivity]: true si [intent] era el «Convertir» de la notificación (y entonces arranca la pasada). */
    fun handle(activity: Activity, intent: Intent?): Boolean {
        if (intent?.action != ACTION) return false
        intent.action = null // una rotación no vuelve a arrancarla
        val store = StoneSettingsStore(activity)
        val token = intent.getStringExtra(EXTRA_TOKEN)
        if (token.isNullOrEmpty() || token != store.text(TOKEN, "")) return true
        NotificationManagerCompat.from(activity).cancel(ID)
        val offer = read(store, OFFER).toSet()
        store.setText(TOKEN, "")
        store.setText(OFFER, "[]")
        val started = offer.isNotEmpty() && Mmpt2Converter.start(activity,
            store.convertSource().toUri(), store.convertDestination().toUri(), only = offer, slow = store.convertSlow())
        Toast.makeText(activity, if (started) activity.resources.getQuantityString(R.plurals.new_music_converting,
            offer.size, offer.size) else activity.getString(R.string.new_music_busy), Toast.LENGTH_LONG).show()
        return true
    }

    private fun read(store: StoneSettingsStore, key: String): List<String> = runCatching {
        val array = JSONArray(store.text(key, "[]"))
        List(array.length()) { array.getString(it) }
    }.getOrDefault(emptyList())

    private fun post(context: Context, offer: List<String>, token: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            context.words.getString(R.string.new_music_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val convert = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
            .setAction(ACTION).putExtra(EXTRA_TOKEN, token)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val names = offer.take(5).joinToString("\n") { NewMusicRules.label(it) } + if (offer.size > 5) "\n…" else ""
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_new_media)
            .setContentTitle(context.words.getQuantityString(R.plurals.new_music_title, offer.size, offer.size))
            .setContentText(context.words.getString(R.string.new_music_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.words.getString(R.string.new_music_text) + "\n" + names))
            .addAction(0, context.words.getString(R.string.new_music_convert), convert)
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        runCatching { NotificationManagerCompat.from(context).notify(ID, notification) }
    }
}
