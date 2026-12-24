package com.zirakusa.stone.nativeapp.data.library.artwork

import android.content.Context
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.zirakusa.stone.nativeapp.motor.MotorNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Only visible artwork is loaded. Memory is bounded; no full-library artwork scan. */
object ArtworkLoader {
    data class VideoFrame(val bitmap: Bitmap?, val width: Int, val height: Int)
    private val cache = object : LruCache<String, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val videoCache = object : LruCache<String, VideoFrame>(3 * 1024 * 1024) {
        override fun sizeOf(key: String, value: VideoFrame) = value.bitmap?.allocationByteCount ?: 1
    }
    private val missing = LruCache<String, Boolean>(256)
    private val slots = Semaphore(2)
    @Volatile private var configured = false

    /** Keeps visible artwork bounded and lets Android reclaim it under memory pressure. */
    fun configure(context: Context) {
        if (configured) return
        synchronized(this) {
            if (configured) return
            val memoryClassMb = context.getSystemService(android.app.ActivityManager::class.java)
                ?.memoryClass ?: 128
            val totalCacheMb = when {
                memoryClassMb <= 64 -> 4
                memoryClassMb <= 128 -> 6
                else -> 8
            }
            cache.resize(totalCacheMb * 1024 * 1024 / 2)
            videoCache.resize(totalCacheMb * 1024 * 1024 / 2)
            context.applicationContext.registerComponentCallbacks(object : ComponentCallbacks2 {
                override fun onConfigurationChanged(newConfig: Configuration) = Unit
                // onLowMemory exige la interfaz de ComponentCallbacks; equivale a TRIM_MEMORY_COMPLETE.
                @Suppress("OVERRIDE_DEPRECATION")
                override fun onLowMemory() = trimMemory()
                // Al salir de Stone (UI oculta) o con poca memoria, se libera la caché de portadas.
                override fun onTrimMemory(level: Int) {
                    if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) trimMemory()
                }
            })
            configured = true
        }
    }

    private fun trimMemory() {
        cache.evictAll()
        videoCache.evictAll()
        missing.evictAll()
    }

    suspend fun load(context: Context, uri: String, modified: Long): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$uri:$modified"
        cache.get(key)?.let { return@withContext it }
        if (missing.get(key) == true) return@withContext null
        slots.withPermit {
            currentCoroutineContext().ensureActive()
            cache.get(key)?.let { return@withPermit it }
            val bitmap = try {
                val source = uri.toUri()
                if (source.scheme == "file") decodeArtworkFile(source.path)
                else if (context.contentResolver.getType(source)?.startsWith("image/") == true) {
                    decodeArtworkContent(context, source)
                }
                else {
                    // La portada que guarda el `.mmpt2`/`.mmpt5` (bloque PICT), leída por el motor; la de los demás, Android.
                    val own = runCatching { context.contentResolver.openFileDescriptor(source, "r")?.detachFd() }.getOrNull()
                        ?.let { if (MotorNative.available) MotorNative.mmpt2Cover(it) else null }
                    (own ?: withRetriever(context, source) { it.embeddedPicture })?.let(::decodeArtworkBytes)
                }
            } catch (_: Exception) { null }
            currentCoroutineContext().ensureActive()
            if (bitmap != null) cache.put(key, bitmap) else missing.put(key, true)
            bitmap
        }
    }

    private fun phoneFrame(context: Context, source: Uri, positionMs: Long, maxDimension: Int): VideoFrame =
        withRetriever(context, source) { retriever ->
            val full = retriever.getFrameAtTime(positionMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@withRetriever null
            val scale = minOf(1f, maxDimension.toFloat() / maxOf(full.width, full.height))
            val small = if (scale == 1f) full else full.scale((full.width * scale).toInt().coerceAtLeast(1),
                (full.height * scale).toInt().coerceAtLeast(1)).also { full.recycle() }
            VideoFrame(small, small.width, small.height)
        } ?: VideoFrame(null, 0, 0)

    private fun <T> withRetriever(context: Context, source: Uri, read: (MediaMetadataRetriever) -> T?): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, source)
            read(retriever)
        } catch (_: RuntimeException) { null } finally { retriever.release() }
    }

    private fun decodeArtworkBytes(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 512) {
            options.inSampleSize *= 2
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun decodeArtworkFile(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 512) {
            options.inSampleSize *= 2
        }
        return BitmapFactory.decodeFile(path, options)
    }

    private fun decodeArtworkContent(context: Context, source: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = 1 }
        while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 512) {
            options.inSampleSize *= 2
        }
        return context.contentResolver.openInputStream(source)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    suspend fun loadVideoFrame(context: Context, uri: String, modified: Long): VideoFrame =
        loadVideoFrameAt(context, uri, modified, 0L, maxDimension = 384)

    /** Loads a bounded thumbnail at a video position for the seek preview strip. */
    suspend fun loadVideoFrameAt(context: Context, uri: String, modified: Long,
        positionMs: Long, maxDimension: Int = 512): VideoFrame =
        withContext(Dispatchers.IO) {
            val safePosition = positionMs.coerceAtLeast(0L)
            val safeDimension = maxDimension.coerceIn(96, 512)
            val key = "$uri:$modified:$safePosition:$safeDimension"
            videoCache.get(key)?.let { return@withContext it }
            slots.withPermit {
                currentCoroutineContext().ensureActive()
                videoCache.get(key)?.let { return@withPermit it }
                // El fotograma de un `.mmpt5` lo decodifica el motor, ya reducido; el de los demás videos, Android.
                val frame = runCatching {
                    val fd = context.contentResolver.openFileDescriptor(uri.toUri(), "r")?.detachFd()
                    val pixels = fd?.let { if (MotorNative.available) MotorNative.mmpt5Frame(it, safePosition, safeDimension) else null }
                    if (pixels == null || pixels.size < 2) phoneFrame(context, uri.toUri(), safePosition, safeDimension) else {
                        val (width, height) = pixels[0] to pixels[1]
                        val bitmap = if (width > 0 && height > 0 && pixels.size == 2 + width * height)
                            Bitmap.createBitmap(pixels, 2, width, width, height, Bitmap.Config.ARGB_8888) else null
                        VideoFrame(bitmap, width, height)
                    }
                }.getOrDefault(VideoFrame(null, 0, 0))
                currentCoroutineContext().ensureActive()
                videoCache.put(key, frame)
                frame
            }
        }
}
