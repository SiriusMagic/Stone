package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.zirakusa.stone.core.MotorSkips
import com.zirakusa.stone.core.MotorStatus
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.motor.MotorNative
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject

/** Progreso de la conversión, compartido por la pantalla de carga, Ajustes, la notificación y el MCP. */
data class ConversionState(
    val phase: Phase = Phase.IDLE,
    val done: Int = 0,
    val total: Int = 0,
    val failed: Int = 0,
    val title: String = "",
    /** Avance de la canción actual, de 0 a 1. */
    val songProgress: Float = 0f,
    /** Canciones que ya tiene el índice de la carpeta de destino. */
    val converted: Int = 0,
    val error: String = "",
    /** Últimas canciones que fallaron, con su motivo (lo que dice el motor). */
    val problems: List<Problem> = emptyList(),
    /** Canciones (no videos) que se miraron en esta pasada. */
    val seen: Int = 0,
    /** Archivos con un formato que el motor aún no lee (ejemplos, hasta 20). */
    val unsupported: List<String> = emptyList(),
    val unsupportedCount: Int = 0,
    /** Canciones que Android no dejó abrir (sin permiso o ya no existen). */
    val unreadable: Int = 0,
    /** Reloj monótono (ms) del último avance publicado: si no cambia, la conversión no avanza. */
    val updatedAt: Long = 0,
) {
    data class Problem(val title: String, val reason: String)

    /** COMPRESSING: el motor baja a la calidad elegida lo que se guardó en Cine. PAUSED: la persona la pausó. */
    enum class Phase { IDLE, INDEXING, CONVERTING, COMPRESSING, PAUSED, FINISHED, FAILED }

    val running get() = phase == Phase.INDEXING || phase == Phase.CONVERTING || phase == Phase.COMPRESSING
    /** Avance total, de 0 a 1. */
    val progress get() = if (total == 0) 0f else ((done + songProgress) / total).coerceIn(0f, 1f)
    /** Terminó sin nada convertido ni por convertir: hay que decir por qué. */
    val empty get() = total == 0 && converted == 0
}

/**
 * Convierte la biblioteca a `.mpt4` en la carpeta de destino que eligió la persona. Kotlin solo abre archivos
 * (permisos de Android); leer, convertir y llevar el índice es Rust ([MotorNative]).
 * Los originales nunca se tocan. Cada archivo se escribe como `.part` y se renombra al terminar.
 * La primera vez todo se guarda en Cine (sin pérdida, la máxima calidad); después el motor comprime cada `.mpt4` a
 * la calidad elegida ([compress]). Así nunca se pierde más de lo que la persona pidió.
 */
class LibraryConverter(private val context: Context) {
    private val resolver get() = context.contentResolver

    suspend fun run(tree: Uri, quality: Int, songs: List<Song>) {
        if (!MotorNative.available) { publish(ConversionState(ConversionState.Phase.FAILED, error = "motor")); return }
        cancelRequested = false
        publish(ConversionState(ConversionState.Phase.INDEXING, title = context.getString(com.zirakusa.stone.nativeapp.R.string.motor_indexing)))
        // Si Stone se cerró en mitad de una canción, esa se salta para no cerrarse otra vez (MotorSkips).
        val settings = StoneSettingsStore(context)
        val skipped = MotorSkips.recover(settings.motorInProgress(), settings.motorSkipped())
        settings.setMotorSkipped(skipped); settings.setMotorInProgress("")
        val skip = MotorSkips.decode(skipped)
        var handle = 0L
        try {
            val root = SafFolder(resolver, tree, DocumentsContract.buildDocumentUriUsingTree(tree,
                DocumentsContract.getTreeDocumentId(tree)))
            handle = MotorNative.catalogOpen(root.readText(CATALOG).orEmpty())
            val music = songs.filter { !it.isVideo && it.uri !in skip }
            val sources = music.map { song -> sourceOf(song) to song }
            val bySource = sources.associate { (source, song) -> source.getString("id") to song }
            // El motor decide qué falta; si una canción trae datos raros, se cuenta aparte y las demás siguen.
            val plan = JSONObject(MotorNative.catalogPending(handle, JSONArray(sources.map { it.first }).toString()))
            val pending = plan.optJSONArray("pending") ?: JSONArray()
            val unsupported = plan.optJSONArray("unsupported") ?: JSONArray()
            var state = ConversionState(ConversionState.Phase.CONVERTING, total = pending.length(),
                converted = JSONObject(MotorNative.catalogJson(handle)).optJSONObject("entries")?.length() ?: 0,
                seen = music.size, unsupportedCount = unsupported.length(),
                unsupported = (0 until minOf(unsupported.length(), 20)).map { unsupported.getString(it) },
                unreadable = plan.optInt("invalid"))
            publish(state)
            val covers = root.childFolder(COVERS)
            for (i in 0 until pending.length()) {
                if (cancelRequested || !currentCoroutineContext().isActive) break
                val source = pending.getJSONObject(i)
                val song = bySource[source.getString("id")] ?: continue
                state = state.copy(title = song.title, songProgress = 0f)
                publish(state)
                settings.setMotorInProgress(song.uri)
                val saved = convertOne(root, covers, handle, source, song, MAX_QUALITY) { part ->
                    publish(state.copy(songProgress = part))
                }
                settings.setMotorInProgress("")
                state = if (saved >= 0) state.copy(done = state.done + 1, converted = saved)
                    else state.failedOn(song.title, lastError)
                publish(state)
                if (saved >= 0 && state.done % SAVE_EVERY == 0) root.writeBytes(CATALOG, MotorNative.catalogJson(handle).toByteArray())
            }
            root.writeBytes(CATALOG, MotorNative.catalogJson(handle).toByteArray())
            if (quality > MAX_QUALITY && !cancelRequested) state = compress(root, handle, quality, state, settings, skip)
            val end = if (cancelRequested) ConversionState.Phase.PAUSED else ConversionState.Phase.FINISHED
            publish(state.copy(phase = end, title = "", songProgress = 0f))
        } catch (e: Throwable) {
            // Nunca cerrar Stone por la conversión: se queda en «La conversión se detuvo» con el motivo.
            publish(_state.value.copy(phase = ConversionState.Phase.FAILED,
                error = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName))
        } finally {
            settings.setMotorInProgress("")
            if (handle != 0L) runCatching { MotorNative.catalogClose(handle) }
        }
    }

    /** Motivo del último fallo de [convertOne] / [compressOne], para mostrarlo. */
    private var lastError = ""

    private fun ConversionState.failedOn(title: String, reason: String) = copy(done = done + 1, failed = failed + 1,
        problems = MotorStatus.keepLast(problems, ConversionState.Problem(title, reason)))

    private fun fail(reason: String): Int { lastError = reason; return -1 }

    /** Convierte una canción; devuelve cuántas tiene ya el índice, o -1 si falló (motivo en [lastError]). */
    private fun convertOne(root: SafFolder, covers: SafFolder?, handle: Long, source: JSONObject, song: Song,
        quality: Int, onPart: (Float) -> Unit): Int {
        val file = MotorNative.catalogFileName(handle, source.toString(), song.title, song.artist)
        if (file.isEmpty()) return fail("sin nombre de archivo")
        val part = root.createPart(file) ?: return fail("no se pudo crear el archivo en la carpeta de destino")
        var cover: ByteArray? = null
        val result = runCatching {
            val input = resolver.openFileDescriptor(source.getString("id").toUri(), "r") ?: error("sin original")
            val output = resolver.openFileDescriptor(part, "rwt") ?: run { input.close(); error("sin destino") }
            val listener = object : MotorNative.Listener {
                override fun onProgress(ms: Long): Boolean {
                    if (song.durationMs > 0) onPart((ms.toFloat() / song.durationMs).coerceIn(0f, 1f))
                    return !cancelRequested
                }
                override fun onCover(bytes: ByteArray) { cover = bytes }
            }
            JSONObject(MotorNative.convert(input.detachFd(), source.getString("name").substringAfterLast('.', ""),
                output.detachFd(), quality, listener))
        }.getOrElse { JSONObject().put("ok", false).put("error", it.message.orEmpty()) }
        if (!result.optBoolean("ok")) { root.discard(part); return fail(result.optString("error")) }
        if (!root.commitPart(part, file)) { root.discard(part); return fail("no se pudo guardar en la carpeta de destino") }
        val coverName = cover?.let { bytes ->
            val name = file.removeSuffix(".mpt4") + ".jpg"
            covers?.let { runCatching { it.writeBytes(name, bytes); name }.getOrNull() }
        }.orEmpty()
        return MotorNative.catalogPut(handle, source.toString(), file, coverName, result.getJSONObject("info").toString())
    }

    /** Baja a [quality] cada `.mpt4` guardado con más calidad. Devuelve el estado final (con sus fallos sumados). */
    private suspend fun compress(root: SafFolder, handle: Long, quality: Int, before: ConversionState,
        settings: StoneSettingsStore, skip: Set<String>): ConversionState {
        val all = JSONArray(MotorNative.catalogCompressible(handle, quality))
        val list = JSONArray((0 until all.length()).map { all.getJSONObject(it) }.filter { it.getString("source") !in skip })
        if (list.length() == 0) return before
        var state = before.copy(phase = ConversionState.Phase.COMPRESSING, done = 0, total = list.length(), title = "",
            songProgress = 0f)
        publish(state)
        for (i in 0 until list.length()) {
            if (cancelRequested || !currentCoroutineContext().isActive) break
            val entry = list.getJSONObject(i)
            val file = entry.getString("file")
            state = state.copy(title = file.removeSuffix(".mpt4"), songProgress = 0f)
            publish(state)
            settings.setMotorInProgress(entry.getString("source"))
            val ok = compressOne(root, handle, entry, quality) { part -> publish(state.copy(songProgress = part)) }
            settings.setMotorInProgress("")
            state = if (ok) state.copy(done = state.done + 1) else state.failedOn(state.title, lastError)
            publish(state)
            if (ok && state.done % SAVE_EVERY == 0) root.writeBytes(CATALOG, MotorNative.catalogJson(handle).toByteArray())
        }
        root.writeBytes(CATALOG, MotorNative.catalogJson(handle).toByteArray())
        // Al terminar, el contador vuelve a ser el de la conversión: así «Listo» y la firma cuentan lo convertido.
        // Una pausa deja la fase en PAUSED (sin firma), así que lo que falta se retoma en la siguiente pasada.
        return before.copy(failed = state.failed, problems = state.problems)
    }

    private fun compressOne(root: SafFolder, handle: Long, entry: JSONObject, quality: Int, onPart: (Float) -> Unit): Boolean {
        val file = entry.getString("file")
        val current = root.uri(file) ?: run { lastError = "falta el .mpt4 en la carpeta"; return false }
        val part = root.createPart(file) ?: run { lastError = "no se pudo crear el archivo en la carpeta de destino"; return false }
        val durationMs = entry.optLong("duration_ms")
        val result = runCatching {
            val input = resolver.openFileDescriptor(current, "r") ?: error("sin .mpt4")
            val output = resolver.openFileDescriptor(part, "rwt") ?: run { input.close(); error("sin destino") }
            val listener = object : MotorNative.Listener {
                override fun onProgress(ms: Long): Boolean {
                    if (durationMs > 0) onPart((ms.toFloat() / durationMs).coerceIn(0f, 1f))
                    return !cancelRequested
                }
                override fun onCover(bytes: ByteArray) = Unit
            }
            JSONObject(MotorNative.recompress(input.detachFd(), output.detachFd(), quality, listener))
        }.getOrElse { JSONObject().put("ok", false).put("error", it.message.orEmpty()) }
        if (!result.optBoolean("ok")) { root.discard(part); lastError = result.optString("error"); return false }
        if (!root.commitPart(part, file)) { root.discard(part); lastError = "no se pudo guardar en la carpeta de destino"; return false }
        val info = result.getJSONObject("info")
        return MotorNative.catalogRecompressed(handle, entry.getString("source"), info.getInt("quality"),
            info.getInt("channels"), info.getLong("bytes"))
    }

    /**
     * Nombre, tamaño y fecha del original: lo que el índice compara para saber si cambió. Si Android no da el
     * nombre, se usa el del final de la dirección; nunca se descarta la canción en silencio.
     */
    private fun sourceOf(song: Song): JSONObject {
        val name = runCatching {
            resolver.query(song.uri.toUri(), arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: Uri.decode(song.uri).substringAfterLast('/').substringAfterLast(':')
        return JSONObject().put("id", song.uri).put("name", name)
            .put("size", song.size.coerceAtLeast(0)).put("modified", song.modifiedMs.coerceAtLeast(0))
    }

    companion object {
        const val CATALOG = "stone-biblioteca.json"
        /** Cine: la primera conversión siempre guarda la máxima calidad. */
        const val MAX_QUALITY = 0
        private const val COVERS = ".portadas"
        private const val SAVE_EVERY = 10

        private val _state = MutableStateFlow(ConversionState())
        val state: StateFlow<ConversionState> = _state.asStateFlow()
        @Volatile private var cancelRequested = false

        fun cancel() { cancelRequested = true }
        internal fun publish(value: ConversionState) { _state.value = value.copy(updatedAt = System.nanoTime() / 1_000_000) }
    }
}
