package com.zirakusa.stone.nativeapp.data.library.user

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.motor.MotorErrors
import com.zirakusa.stone.nativeapp.motor.MotorNative
import org.json.JSONObject
import java.io.File

object SongActions {
    fun share(context: Context, uri: String, title: String) {
        val source = uri.toUri()
        val shareUri = if (source.scheme == "content") source else {
            val file = source.path?.let(::File) ?: error("La canción no tiene una ruta válida")
            require(file.exists()) { "La canción ya no está disponible." }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = context.contentResolver.getType(shareUri) ?: audioMime(uri)
            putExtra(Intent.EXTRA_STREAM, shareUri)
            clipData = ClipData.newUri(context.contentResolver, title, shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Compartir canción"))
    }

    /** Shares several songs or videos in one chooser. */
    fun shareMany(context: Context, songs: List<com.zirakusa.stone.core.Song>) {
        if (songs.size == 1) return share(context, songs.first().uri, songs.first().title)
        val uris = ArrayList(songs.map { song ->
            val source = song.uri.toUri()
            if (source.scheme == "content") source
            else FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(source.path!!))
        })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (songs.all { it.isVideo }) "video/*" else if (songs.none { it.isVideo }) "audio/*" else "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = ClipData.newUri(context.contentResolver, "Stone", uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Compartir"))
    }

    fun requestWriteSettings(context: Context) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
            "package:${context.packageName}".toUri()))
    }

    fun canSetRingtone(context: Context) = Settings.System.canWrite(context)

    /**
     * Tono de llamada: 30 s desde [startMs]. el motor saca ese trozo en WAV, sea cual sea
     * el formato de la canción (Android no sabe sonar `.mmpt2`); el tono se guarda en Tonos/Stone.
     */
    fun setRingtone(context: Context, source: String, title: String, startMs: Int) {
        check(canSetRingtone(context)) { "Debes permitir que Stone modifique los ajustes del sistema." }
        val resolver = context.contentResolver
        val safeTitle = title.replace(Regex("[^A-Za-z0-9 _-]"), "").take(60).ifBlank { "Stone ringtone" }
        val clip = createClip(context, source, startMs)
        try {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$safeTitle-${startMs / 1000}s.wav")
                put(MediaStore.Audio.Media.TITLE, safeTitle)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
                put(MediaStore.Audio.Media.IS_RINGTONE, true); put(MediaStore.Audio.Media.IS_MUSIC, false)
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Audio.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_RINGTONES + "/Stone")
            }
            val target = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Android no pudo crear el tono")
            try {
                clip.inputStream().use { input -> (resolver.openOutputStream(target, "w") ?: error("Android no pudo crear el tono"))
                    .use(input::copyTo) }
                RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, target)
            } catch (error: Exception) { resolver.delete(target, null, null); throw error }
        } finally { clip.delete() }
    }

    private fun createClip(context: Context, value: String, startMs: Int): File {
        check(MotorNative.available) { "El motor de Stone no está disponible en este teléfono" }
        val output = File.createTempFile("stone-ringtone-", ".wav", context.cacheDir)
        try {
            val inFd = context.contentResolver.openFileDescriptor(value.toUri(), "r")?.detachFd()
                ?: error("No se pudo abrir la canción")
            val outFd = ParcelFileDescriptor.open(output, ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_TRUNCATE).detachFd()
            val result = JSONObject(MotorNative.mmpt2Ringtone(inFd, outFd, startMs.coerceAtLeast(0).toLong(), 30_000))
            check(result.optBoolean("ok")) { MotorErrors.text(context.words, result.optString("error", "No se pudo crear el tono")) }
            return output
        } catch (error: Exception) { output.delete(); throw error }
    }

    private fun audioMime(value: String) = when (value.substringAfterLast('.', "").lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "ogg", "oga", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "mp4", "m4v" -> "video/mp4"
        "mmpt5", "mkv", "webm", "mov", "3gp" -> "video/*"
        else -> "application/octet-stream"
    }
}
