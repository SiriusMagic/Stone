package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.documentfile.provider.DocumentFile
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.motor.MotorNative
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Reglas puras del convertidor (sin Android): qué archivos entran, cómo se llaman y cuáles se saltan. */
object Mmpt2Naming {
    /** Formatos que el convertidor sabe leer (`convertidor/`: MP3, AAC/M4A/MP4 de audio, FLAC, OGG, WAV). */
    val SOURCE_EXTENSIONS = setOf("mp3", "m4a", "mp4", "aac", "flac", "ogg", "oga", "wav")

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isSource(name: String): Boolean = name.contains('.') && extensionOf(name) in SOURCE_EXTENSIONS

    /** «Canción.mp3» → «Canción»: base del nombre de salida. No cambiar: decide qué ya está convertido. */
    fun titleOf(name: String): String = name.substringBeforeLast('.')

    /**
     * Título de reserva cuando el original no trae etiqueta de título: «_Let_s_raise__(MP3_320K).mp3» →
     * «Let s raise (MP3 320K)». Los guiones bajos de las descargas pasan a espacios.
     */
    fun displayTitleOf(name: String): String =
        titleOf(name).replace('_', ' ').replace(Regex("\\s+"), " ").trim().ifEmpty { titleOf(name) }

    /** Una tarea por archivo de origen, en el mismo orden. [skip]: ya existe su salida, no se toca. */
    data class Job(val source: String, val output: String, val skip: Boolean)

    /**
     * Nombres de salida para los originales de una carpeta. Dos originales que comparten nombre («a.mp3» y
     * «a.m4a») no se pisan: el segundo sale como «a (2).mmpt2». Nunca se sobrescribe lo que ya existe en destino.
     */
    fun plan(sources: List<String>, existing: Set<String>): List<Job> {
        val claimed = HashSet<String>()
        return sources.map { source ->
            val base = titleOf(source)
            var n = 1
            var output: String
            do {
                output = if (n == 1) "$base.mmpt2" else "$base ($n).mmpt2"
                n++
            } while (output in claimed)
            claimed += output
            Job(source, output, skip = output in existing)
        }
    }
}

/**
 * Convierte la música de una carpeta de origen (SAF) a `.mmpt2` en una carpeta de destino, espejando las subcarpetas.
 * Los originales no se tocan. Cada salida se escribe como `.part` y solo se renombra si terminó bien.
 * Corre en un proceso de Stone: si Android cierra la app, la pasada se reanuda al volver a iniciarla (lo ya hecho se salta).
 */
object Mmpt2Converter {
    data class Progress(
        val running: Boolean = false,
        val index: Int = 0,
        val total: Int = 0,
        val current: String = "",
        val converted: Int = 0,
        val skipped: Int = 0,
        /** Ya convertidos a los que se les añadió portada, letra y etiquetas del original. */
        val completed: Int = 0,
        val failed: Int = 0,
        val lastError: String = "",
        /** Mensaje final de la última pasada («Listo…», «Detenido…»); vacío mientras corre. */
        val message: String = "",
    )

    private val _state = MutableStateFlow(Progress())
    val state: StateFlow<Progress> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var stopRequested = false

    /** Arranca una pasada. False si ya hay una corriendo. */
    fun start(context: Context, source: Uri, destination: Uri): Boolean {
        if (_state.value.running) return false
        stopRequested = false
        _state.value = Progress(running = true)
        val app = context.applicationContext
        scope.launch { runPass(app, source, destination) }
        return true
    }

    /** Pide parar: el archivo en curso termina, y no se empieza ninguno más. */
    fun stop() { stopRequested = true }

    private class Pass(val ctx: Context) {
        var converted = 0
        var skipped = 0
        var completed = 0
        var failed = 0
        var index = 0
        var lastError = ""
    }

    private fun runPass(ctx: Context, source: Uri, destination: Uri) {
        val srcRoot = DocumentFile.fromTreeUri(ctx, source)
        val dstRoot = DocumentFile.fromTreeUri(ctx, destination)
        val message = when {
            !MotorNative.available -> ctx.getString(R.string.conv_no_engine)
            srcRoot == null || dstRoot == null || !srcRoot.canRead() || !dstRoot.canWrite() ->
                ctx.getString(R.string.conv_no_access)
            else -> convertTree(Pass(ctx), srcRoot, dstRoot)
        }
        _state.update { it.copy(running = false, current = "", message = message) }
    }

    /** Devuelve el mensaje final. Recorre el árbol de origen, creando en destino las mismas subcarpetas. */
    private fun convertTree(pass: Pass, srcRoot: DocumentFile, dstRoot: DocumentFile): String {
        // Primero se cuentan los originales, para mostrar «3 de 12».
        val dirs = LinkedHashMap<List<String>, Pair<DocumentFile, MutableList<DocumentFile>>>()
        collect(srcRoot, emptyList(), dirs)
        val total = dirs.values.sumOf { it.second.size }
        _state.update { it.copy(total = total) }
        if (total == 0) return pass.ctx.getString(R.string.conv_empty)

        for ((path, entry) in dirs) {
            if (stopRequested) break
            val dst = ensureDir(dstRoot, path) ?: continue
            val sources = entry.second.sortedBy { it.name.orEmpty() }
            val existing = dst.listFiles().mapNotNull { it.name }.toSet()
            val jobs = Mmpt2Naming.plan(sources.map { it.name.orEmpty() }, existing)
            for (job in jobs) {
                if (stopRequested) break
                pass.index++
                val file = sources.first { it.name == job.source }
                if (job.skip) {
                    // Convertido antes de que se guardaran etiquetas: se le añaden sin volver a convertir el audio.
                    publish(pass, job.source)
                    when (completeOne(pass.ctx, file, dst, job.output)) {
                        Completion.DONE -> pass.completed++
                        Completion.NOT_NEEDED -> pass.skipped++
                        Completion.FAILED -> pass.skipped++
                    }
                    publish(pass, job.source)
                    continue
                }
                publish(pass, job.source)
                val error = convertOne(pass.ctx, file, dst, job.output)
                if (error == null) pass.converted++ else { pass.failed++; pass.lastError = "${job.source}: $error" }
                publish(pass, job.source)
            }
        }
        val base = pass.ctx.getString(
            if (stopRequested) R.string.conv_stopped else R.string.conv_done, pass.converted, pass.skipped, pass.failed)
        val done = if (pass.completed > 0) "$base " + pass.ctx.resources.getQuantityString(
            R.plurals.conv_completed, pass.completed, pass.completed) else base
        return if (pass.failed > 0 && pass.lastError.isNotEmpty()) "$done ${pass.lastError}" else done
    }

    private fun publish(pass: Pass, current: String) {
        _state.update {
            it.copy(index = pass.index, current = current, converted = pass.converted, skipped = pass.skipped,
                completed = pass.completed, failed = pass.failed, lastError = pass.lastError)
        }
    }

    /** Reúne los originales por subcarpeta (ruta relativa como lista). */
    private fun collect(dir: DocumentFile, path: List<String>,
                        out: MutableMap<List<String>, Pair<DocumentFile, MutableList<DocumentFile>>>) {
        val files = dir.listFiles()
        val sources = files.filter { it.isFile && Mmpt2Naming.isSource(it.name.orEmpty()) }
        if (sources.isNotEmpty()) out[path] = dir to sources.toMutableList()
        for (child in files) if (child.isDirectory) collect(child, path + child.name.orEmpty(), out)
    }

    /** Carpeta de destino para [path], creándola si falta. */
    private fun ensureDir(root: DocumentFile, path: List<String>): DocumentFile? {
        var dir: DocumentFile = root
        for (name in path) {
            dir = dir.findFile(name)?.takeIf { it.isDirectory } ?: dir.createDirectory(name) ?: return null
        }
        return dir
    }

    /** Convierte un original. Devuelve null si salió bien, o el motivo. */
    private fun convertOne(ctx: Context, file: DocumentFile, dst: DocumentFile, output: String): String? {
        val part = "$output.part"
        dst.findFile(part)?.delete() // restos de una pasada interrumpida: son nuestros
        val target = dst.createFile("application/octet-stream", part) ?: return "no se pudo crear la salida"
        val name = file.name.orEmpty()
        val inFd = ctx.contentResolver.openFileDescriptor(file.uri, "r")?.detachFd()
            ?: run { target.delete(); return "no se pudo abrir el original" }
        val outFd = ctx.contentResolver.openFileDescriptor(target.uri, "w")?.detachFd()
            ?: run { target.delete(); return "no se pudo escribir la salida" }
        val json = runCatching {
            JSONObject(MotorNative.mmpt2Convert(inFd, Mmpt2Naming.extensionOf(name), outFd, Mmpt2Naming.displayTitleOf(name)))
        }.getOrElse { return fail(target, "motor no responde") }
        if (!json.optBoolean("ok")) return fail(target, json.optString("error", "error desconocido"))
        if (!target.renameTo(output)) return fail(target, "no se pudo dar el nombre final")
        return null
    }

    private enum class Completion { DONE, NOT_NEEDED, FAILED }

    /**
     * Si el `.mmpt2` [output] se convirtió antes de que el convertidor guardara etiquetas, le añade las del original
     * (portada, letra, artista…) escribiendo un `.part` y sustituyéndolo al final; el audio no se toca. Un fallo deja
     * el archivo como estaba.
     */
    private fun completeOne(ctx: Context, file: DocumentFile, dst: DocumentFile, output: String): Completion {
        val current = dst.findFile(output)?.takeIf { it.isFile } ?: return Completion.NOT_NEEDED
        val info = Mmpt2Songs(ctx).info(current.uri) ?: return Completion.FAILED
        if (info.sourceRead) return Completion.NOT_NEEDED
        val part = "$output.part"
        dst.findFile(part)?.delete()
        val target = dst.createFile("application/octet-stream", part) ?: return Completion.FAILED
        val name = file.name.orEmpty()
        val resolver = ctx.contentResolver
        val srcFd = resolver.openFileDescriptor(file.uri, "r")?.detachFd() ?: run { target.delete(); return Completion.FAILED }
        val mmptFd = resolver.openFileDescriptor(current.uri, "r")?.detachFd()
            ?: run { ParcelFileDescriptor.adoptFd(srcFd).close(); target.delete(); return Completion.FAILED }
        val outFd = resolver.openFileDescriptor(target.uri, "w")?.detachFd() ?: run {
            ParcelFileDescriptor.adoptFd(srcFd).close(); ParcelFileDescriptor.adoptFd(mmptFd).close()
            target.delete(); return Completion.FAILED
        }
        val ok = runCatching {
            JSONObject(MotorNative.mmpt2Complete(srcFd, Mmpt2Naming.extensionOf(name), mmptFd, outFd,
                Mmpt2Naming.displayTitleOf(name))).optBoolean("ok")
        }.getOrDefault(false)
        if (!ok) { target.delete(); return Completion.FAILED }
        // El nuevo ya está entero: se quita el viejo y el nuevo toma su nombre.
        if (!current.delete() || !target.renameTo(output)) { target.delete(); return Completion.FAILED }
        return Completion.DONE
    }

    private fun fail(target: DocumentFile, reason: String): String {
        target.delete()
        return reason
    }
}
