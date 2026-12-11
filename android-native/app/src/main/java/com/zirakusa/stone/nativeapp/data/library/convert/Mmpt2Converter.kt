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
    /** Videos (familia MP4) que el convertidor pasa a `.mmpt5`. Un MP4 sin imagen sale como `.mmpt2`. */
    val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "3gp", "3g2")

    /** Formatos que el convertidor sabe leer (`convertidor/`: MP3, AAC/M4A, FLAC, OGG, WAV y los videos MP4). */
    val SOURCE_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "wav") + VIDEO_EXTENSIONS

    fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun isSource(name: String): Boolean = name.contains('.') && extensionOf(name) in SOURCE_EXTENSIONS

    fun isVideoSource(name: String): Boolean = name.contains('.') && extensionOf(name) in VIDEO_EXTENSIONS

    /** «Canción.mp3» → «Canción»: base del nombre de salida. No cambiar: decide qué ya está convertido. */
    fun titleOf(name: String): String = name.substringBeforeLast('.')

    /**
     * Título de reserva cuando el original no trae etiqueta de título: «_Let_s_raise__(MP3_320K).mp3» →
     * «Let s raise (MP3 320K)». Los guiones bajos de las descargas pasan a espacios.
     */
    fun displayTitleOf(name: String): String =
        titleOf(name).replace('_', ' ').replace(Regex("\\s+"), " ").trim().ifEmpty { titleOf(name) }

    /**
     * Una tarea por archivo de origen, en el mismo orden. [skip]: ya existe su salida, no se toca. Un video sale como
     * `.mmpt5` ([output]); si resulta no tener imagen, su sonido sale como [audioOutput] (`.mmpt2`), que se salta si
     * ya existe ([audioExists]).
     */
    data class Job(val source: String, val output: String, val skip: Boolean,
        val audioOutput: String = output, val audioExists: Boolean = skip) {
        val video: Boolean get() = output.endsWith(".mmpt5")
    }

    /**
     * Nombres de salida para los originales de una carpeta. Dos originales que comparten nombre («a.mp3» y
     * «a.m4a») no se pisan: el segundo sale como «a (2).mmpt2». Nunca se sobrescribe lo que ya existe en destino.
     */
    fun plan(sources: List<String>, existing: Set<String>): List<Job> {
        val claimed = HashSet<String>()
        fun claim(base: String, extension: String): String {
            var n = 1
            var output: String
            do {
                output = if (n == 1) "$base.$extension" else "$base ($n).$extension"
                n++
            } while (output in claimed)
            claimed += output
            return output
        }
        return sources.map { source ->
            val base = titleOf(source)
            val audio = claim(base, "mmpt2")
            if (!isVideoSource(source)) return@map Job(source, audio, skip = audio in existing)
            val video = claim(base, "mmpt5")
            Job(source, video, skip = video in existing, audioOutput = audio, audioExists = audio in existing)
        }
    }
}

/**
 * Convierte la música de una carpeta de origen (SAF) a `.mmpt2`, y los videos a `.mmpt5`, en una carpeta de destino,
 * espejando las subcarpetas.
 * Los originales no se tocan. Cada salida se escribe como `.part` y solo se renombra si terminó bien.
 * Corre en un proceso de Stone, acompañada de [ConvertService] (primer plano), así que sigue con la pantalla apagada.
 * Si Android cierra la app, lo ya hecho se salta al volver a iniciarla.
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
        /** Avance dentro del archivo en curso (0..1): los videos tardan, el audio va de un salto. */
        val file: Float = 0f,
        /** Mensaje final de la última pasada («Listo…», «Detenido…»); vacío mientras corre. */
        val message: String = "",
    )

    private val _state = MutableStateFlow(Progress())
    val state: StateFlow<Progress> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var stopRequested = false

    /**
     * Arranca una pasada. [only]: claves de [NewMusicRules.key] de los originales a convertir (la música nueva que avisó
     * la notificación); null = toda la carpeta. False si ya hay una corriendo.
     */
    fun start(context: Context, source: Uri, destination: Uri, only: Set<String>? = null): Boolean {
        if (_state.value.running) return false
        stopRequested = false
        _state.value = Progress(running = true)
        val app = context.applicationContext
        scope.launch {
            runPass(app, source, destination, only)
            // La biblioteca suma lo convertido en cuanto termina, sin esperar al siguiente escaneo.
            if (_state.value.converted > 0)
                com.zirakusa.stone.nativeapp.data.library.scan.DeviceMediaAccess.rescanRequests.tryEmit(Unit)
        }
        // Primer plano: sin él, Android congela Stone al salir de la app y la pasada se queda parada.
        ConvertService.follow(app)
        return true
    }

    /**
     * Originales de [source] que aún no tienen su `.mmpt2`/`.mmpt5` en [destination], como claves de [NewMusicRules.key].
     * Solo lee: no crea carpetas ni toca archivos. Vacío si falta alguna carpeta o el permiso. Llamar fuera del hilo principal.
     */
    fun pending(context: Context, source: Uri, destination: Uri): List<String> {
        val srcRoot = runCatching { DocumentFile.fromTreeUri(context, source) }.getOrNull() ?: return emptyList()
        val dstRoot = runCatching { DocumentFile.fromTreeUri(context, destination) }.getOrNull() ?: return emptyList()
        if (!srcRoot.canRead() || !dstRoot.canRead()) return emptyList()
        val dirs = LinkedHashMap<List<String>, Pair<DocumentFile, MutableList<DocumentFile>>>()
        collect(srcRoot, emptyList(), dirs)
        return dirs.flatMap { (path, entry) ->
            val existing = findDir(dstRoot, path)?.listFiles()?.mapNotNull { it.name }?.toSet().orEmpty()
            Mmpt2Naming.plan(entry.second.mapNotNull { it.name }.sorted(), existing)
                .filterNot { it.skip }.map { NewMusicRules.key(path, it.source) }
        }
    }

    /** Carpeta de destino para [path] si ya existe (sin crearla). */
    private fun findDir(root: DocumentFile, path: List<String>): DocumentFile? {
        var dir: DocumentFile = root
        for (name in path) dir = dir.findFile(name)?.takeIf { it.isDirectory } ?: return null
        return dir
    }

    /** Pide parar: un audio en curso termina, un video se corta (se borra su `.part`) y no se empieza ninguno más. */
    fun stop() { stopRequested = true }

    private class Pass(val ctx: Context) {
        var converted = 0
        var skipped = 0
        var completed = 0
        var failed = 0
        var index = 0
        var lastError = ""
    }

    private fun runPass(ctx: Context, source: Uri, destination: Uri, only: Set<String>?) {
        val srcRoot = DocumentFile.fromTreeUri(ctx, source)
        val dstRoot = DocumentFile.fromTreeUri(ctx, destination)
        val message = when {
            !MotorNative.available -> ctx.getString(R.string.conv_no_engine)
            srcRoot == null || dstRoot == null || !srcRoot.canRead() || !dstRoot.canWrite() ->
                ctx.getString(R.string.conv_no_access)
            else -> convertTree(Pass(ctx), srcRoot, dstRoot, only)
        }
        _state.update { it.copy(running = false, current = "", message = message) }
    }

    /** Devuelve el mensaje final. Recorre el árbol de origen, creando en destino las mismas subcarpetas. */
    private fun convertTree(pass: Pass, srcRoot: DocumentFile, dstRoot: DocumentFile, only: Set<String>?): String {
        // Primero se cuentan los originales, para mostrar «3 de 12».
        val dirs = LinkedHashMap<List<String>, Pair<DocumentFile, MutableList<DocumentFile>>>()
        collect(srcRoot, emptyList(), dirs)
        fun chosen(path: List<String>, name: String) = only == null || NewMusicRules.key(path, name) in only
        val total = dirs.entries.sumOf { (path, entry) -> entry.second.count { chosen(path, it.name.orEmpty()) } }
        _state.update { it.copy(total = total) }
        if (total == 0) return pass.ctx.getString(R.string.conv_empty)

        for ((path, entry) in dirs) {
            if (stopRequested) break
            if (entry.second.none { chosen(path, it.name.orEmpty()) }) continue
            val dst = ensureDir(dstRoot, path) ?: continue
            val sources = entry.second.sortedBy { it.name.orEmpty() }
            val existing = dst.listFiles().mapNotNull { it.name }.toSet()
            // El plan se hace con toda la carpeta, para que los nombres de salida sean los mismos que en una pasada completa.
            val jobs = Mmpt2Naming.plan(sources.map { it.name.orEmpty() }, existing)
            for (job in jobs) {
                if (stopRequested) break
                if (!chosen(path, job.source)) continue
                pass.index++
                val file = sources.first { it.name == job.source }
                if (job.skip && job.video) {
                    pass.skipped++
                    publish(pass, job.source, 1f)
                    continue
                }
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
                val result = if (job.video) convertVideo(pass, file, dst, job) else convertOne(pass.ctx, file, dst, job.output)
                when {
                    result == null -> pass.converted++
                    result == ALREADY -> pass.skipped++
                    result == CANCELLED -> Unit
                    else -> { pass.failed++; pass.lastError = "${job.source}: $result" }
                }
                publish(pass, job.source, 1f)
            }
        }
        val base = pass.ctx.getString(
            if (stopRequested) R.string.conv_stopped else R.string.conv_done, pass.converted, pass.skipped, pass.failed)
        val done = if (pass.completed > 0) "$base " + pass.ctx.resources.getQuantityString(
            R.plurals.conv_completed, pass.completed, pass.completed) else base
        return if (pass.failed > 0 && pass.lastError.isNotEmpty()) "$done ${pass.lastError}" else done
    }

    private fun publish(pass: Pass, current: String, file: Float = 0f) {
        _state.update {
            it.copy(index = pass.index, current = current, converted = pass.converted, skipped = pass.skipped,
                completed = pass.completed, failed = pass.failed, lastError = pass.lastError, file = file)
        }
    }

    /**
     * Convierte un video a `.mmpt5`: el motor lee el MP4, decodifica la imagen y la vuelve a codificar con el códec
     * propio. Puede tardar varios minutos; «Detener» lo corta y borra el `.part`. Si el MP4 no trae imagen, sale su
     * sonido como `.mmpt2` (o se salta si ya existe). Null si salió bien, [ALREADY], [CANCELLED] o el motivo.
     */
    private fun convertVideo(pass: Pass, file: DocumentFile, dst: DocumentFile, job: Mmpt2Naming.Job): String? {
        val ctx = pass.ctx
        val part = "${job.output}.part"
        dst.findFile(part)?.delete() // restos de una pasada interrumpida: son nuestros
        val target = dst.createFile("application/octet-stream", part) ?: return "no se pudo crear la salida"
        val name = file.name.orEmpty()
        val inFd = ctx.contentResolver.openFileDescriptor(file.uri, "r")?.detachFd()
            ?: run { target.delete(); return "no se pudo abrir el original" }
        val outFd = ctx.contentResolver.openFileDescriptor(target.uri, "w")?.detachFd()
            ?: run { target.delete(); return "no se pudo escribir la salida" }
        val json = runCatching {
            JSONObject(MotorNative.mmpt5Convert(inFd, outFd, Mmpt2Naming.displayTitleOf(name)) { perMille ->
                publish(pass, job.source, perMille / 1000f)
                !stopRequested
            })
        }.getOrElse { return fail(target, "motor no responde") }
        if (!json.optBoolean("ok")) {
            target.delete()
            return when {
                json.optBoolean("cancelled") -> CANCELLED
                json.optBoolean("noVideo") && job.audioExists -> ALREADY
                json.optBoolean("noVideo") -> convertOne(ctx, file, dst, job.audioOutput)
                else -> json.optString("error", "error desconocido")
            }
        }
        if (!target.renameTo(job.output)) return fail(target, "no se pudo dar el nombre final")
        return null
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

    private const val ALREADY = "\u0000ya"
    private const val CANCELLED = "\u0000cancelado"

    private fun fail(target: DocumentFile, reason: String): String {
        target.delete()
        return reason
    }
}
