package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.scan.SongJson
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import com.zirakusa.stone.nativeapp.motor.MotorNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * «Cargar música de la carpeta»: las canciones ya convertidas (`.mpt4`) de la carpeta de destino entran en la
 * biblioteca y suenan con el motor, aunque el original ya no esté (otro teléfono, tarjeta retirada, borrado).
 * Rust lee el índice y arma la lista ([MotorNative.catalogLibrary]); Kotlin solo resuelve las direcciones SAF.
 * Las que tienen su original en la biblioteca no se repiten: esas ya suenan desde su `.mpt4`.
 */
class MotorSongs(context: Context) {
    private val appContext = context.applicationContext
    private val index = File(appContext.filesDir, "motor-library.json")

    /** Lo que pasó al cargar: cuántas hay, cuántas ya estaban por su original y, si falló, por qué. */
    data class Result(val songs: Int, val alreadyInLibrary: Int, val missing: Int, val error: String = "")

    /** ¿La persona ya cargó la carpeta alguna vez? Entonces se vuelve a leer sola al terminar cada conversión. */
    val loaded: Boolean get() = index.exists()

    /**
     * Canciones cargadas, sin las que tienen su original entre [knownUris] ni aquellas cuyo original la persona
     * borró en Stone ([droppedSources], ids `local:…` en la papelera o eliminados): borrar una canción también
     * esconde su copia convertida, para que no vuelva a aparecer.
     */
    @Synchronized fun songs(knownUris: Set<String>, droppedSources: Set<String> = emptySet()): List<Song> = runCatching {
        entries().filter { it.optString("source").let { source -> source !in knownUris && sourceId(source) !in droppedSources } }
            .map { SongJson.fromJson(it.getJSONObject("song")) }
    }.getOrDefault(emptyList())

    /**
     * El original [sourceUri] se eliminó para siempre: quita su copia de la lista y devuelve la dirección del
     * `.mpt4` para borrarlo también (o null si no había copia cargada).
     */
    @Synchronized fun forget(sourceUri: String): String? = runCatching {
        val all = entries()
        val gone = all.filter { it.optString("source") == sourceUri }
        if (gone.isEmpty()) return null
        write(JSONArray(all - gone.toSet()))
        gone.first().getJSONObject("song").optString("uri").takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun entries(): List<JSONObject> {
        val values = JSONArray(index.takeIf(File::exists)?.readText() ?: return emptyList())
        return List(values.length()) { values.getJSONObject(it) }
    }

    /** Lee la carpeta de destino y guarda sus canciones. Fuera del hilo principal. */
    suspend fun load(knownUris: Collection<String>): Result = withContext(Dispatchers.IO) {
        if (!MotorNative.available) return@withContext Result(0, 0, 0, "motor")
        val folder = StoneSettingsStore(appContext).motorFolder()
        if (folder.isEmpty()) return@withContext Result(0, 0, 0, "folder")
        var handle = 0L
        try {
            val tree = folder.toUri()
            val root = SafFolder(appContext.contentResolver, tree,
                DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)))
            val catalog = root.readText(LibraryConverter.CATALOG) ?: return@withContext Result(0, 0, 0, "empty")
            handle = MotorNative.catalogOpen(catalog)
            val list = JSONArray(MotorNative.catalogLibrary(handle, JSONArray(knownUris.toList()).toString()))
            val covers = root.childFolder(COVERS)
            val label = label(tree)
            var missing = 0
            var already = 0
            val saved = JSONArray()
            for (i in 0 until list.length()) {
                val item = list.getJSONObject(i)
                val uri = root.uri(item.optString("file")) ?: run { missing++; null } ?: continue
                if (item.optBoolean("in_library")) already++
                val cover = item.optString("cover").takeIf { it.isNotEmpty() }?.let { covers?.uri(it) }
                val song = Song(uri.toString(), item.optString("title"), item.optString("artist"), item.optString("album"),
                    label, item.optLong("duration_ms"), item.optLong("bytes"), 0L,
                    artworkUri = cover?.toString().orEmpty(), genre = item.optString("genre"))
                saved.put(JSONObject().put("source", item.optString("source")).put("song", SongJson.toJson(song)))
            }
            write(saved)
            changes.tryEmit(Unit)
            Result(saved.length(), already, missing, if (saved.length() == 0) "empty" else "")
        } catch (e: Throwable) {
            Result(0, 0, 0, e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
        } finally {
            if (handle != 0L) runCatching { MotorNative.catalogClose(handle) }
        }
    }

    @Synchronized private fun write(values: JSONArray) {
        val temporary = File(index.parentFile, "motor-library.json.tmp")
        temporary.writeText(values.toString())
        if (!temporary.renameTo(index)) { temporary.copyTo(index, overwrite = true); temporary.delete() }
    }

    private fun label(tree: Uri) = runCatching {
        DocumentsContract.getTreeDocumentId(tree).substringAfter(':').substringAfterLast('/').ifEmpty { "Stone" }
    }.getOrDefault("Stone")

    companion object {
        private const val COVERS = ".portadas"
        private fun sourceId(source: String) = "local:$source"
        private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        /** Avisa a la biblioteca de que hay canciones nuevas cargadas. */
        val updates = changes.asSharedFlow()
    }
}
