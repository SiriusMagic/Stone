package com.zirakusa.stone.nativeapp.data.library.convert

import com.zirakusa.stone.nativeapp.data.persistence.words
import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.documentfile.provider.DocumentFile
import com.zirakusa.stone.nativeapp.R
import com.zirakusa.stone.nativeapp.motor.MotorErrors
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
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

/**
 * Convierte la música de una carpeta de origen (SAF) a `.mmpt2`, y los videos a `.mmpt5`, en una carpeta de destino,
 * espejando las subcarpetas.
 * Es opcional (la biblioteca reproduce también los originales). Android decodifica el original; el motor lo escribe.
 * Los originales no se tocan. Cada salida se escribe como `.part` y solo se renombra si terminó bien.
 * Corre en un proceso de Stone, acompañada de [ConvertService] (primer plano), así que sigue con la pantalla apagada.
 * Si Android cierra la app, lo ya hecho se salta al volver a iniciarla.
 * Ritmo ([ConvertPace]): dos canciones a la vez si el teléfono da para ello; con «Convertir sin prisa» ([slow]), una,
 * con prioridad baja y una pausa entre canciones. Los videos van siempre de uno en uno.
 */
object Mmpt2Converter {
    data class Progress(
        val running: Boolean = false,
        /** Archivos empezados («3 de 12»). */
        val index: Int = 0,
        val total: Int = 0,
        val current: String = "",
        /** Archivos terminados (convertidos, saltados o fallidos): lo que marca la barra. */
        val done: Int = 0,
        val converted: Int = 0,
        val skipped: Int = 0,
        /** Ya convertidos a los que se les añadió portada, letra y etiquetas del original. */
        val completed: Int = 0,
        val failed: Int = 0,
        val lastError: String = "",
        /** Avance dentro del video en curso (0..1): los videos tardan, el audio va de un salto. */
        val file: Float = 0f,
        /** Mensaje final de la última pasada («Listo…», «Detenido…»); vacío mientras corre. */
        val message: String = "",
    ) {
        /** Avance de toda la pasada (0..1). */
        val fraction: Float get() = if (total > 0) ((done + file) / total).coerceIn(0f, 1f) else 0f
    }

    private val _state = MutableStateFlow(Progress())
    val state: StateFlow<Progress> = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var stopRequested = false

    /** «Convertir sin prisa»: se puede cambiar a mitad de una pasada; vale desde la siguiente canción. */
    @Volatile var slow = false

    /**
     * Arranca una pasada. [only]: claves de [NewMusicRules.key] de los originales a convertir (la música nueva que avisó
     * la notificación); null = toda la carpeta. False si ya hay una corriendo.
     */
    fun start(context: Context, source: Uri, destination: Uri, only: Set<String>? = null, slow: Boolean = this.slow): Boolean {
        if (_state.value.running) return false
        stopRequested = false
        this.slow = slow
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
        val resolver = context.contentResolver
        val srcRoot = SafDir.root(resolver, source) ?: return emptyList()
        val dstRoot = SafDir.root(resolver, destination) ?: return emptyList()
        return folders(srcRoot).flatMap { folder ->
            val existing = findDir(dstRoot, folder.path)?.names().orEmpty()
            Mmpt2Naming.plan(folder.sources.map { it.name }, existing).filterNot { it.skip }
                .map { NewMusicRules.key(folder.path, it.source) }
        }
    }

    /** Pide parar: un audio en curso termina, un video se corta (se borra su `.part`) y no se empieza ninguno más. */
    fun stop() { stopRequested = true }

    /** Una carpeta de origen con música: su ruta relativa y sus originales, ordenados por nombre. */
    private class Folder(val path: List<String>, val dir: SafDir, val sources: List<SafDir.Child>)

    /** Un archivo por convertir: de dónde sale, a qué carpeta va y con qué nombre. */
    private class Task(val source: Uri, val dst: SafDir, val job: Mmpt2Naming.Job)

    private class Pass(val ctx: Context) {
        var started = 0
        var done = 0
        var converted = 0
        var skipped = 0
        var completed = 0
        var failed = 0
        var lastError = ""
    }

    private fun runPass(ctx: Context, source: Uri, destination: Uri, only: Set<String>?) {
        val srcRoot = SafDir.root(ctx.contentResolver, source)
        val dstRoot = SafDir.root(ctx.contentResolver, destination)
        val writable = runCatching { DocumentFile.fromTreeUri(ctx, destination)?.canWrite() == true }.getOrDefault(false)
        val message = when {
            !MotorNative.available -> ctx.words.getString(R.string.conv_no_engine)
            srcRoot == null || dstRoot == null || !writable -> ctx.words.getString(R.string.conv_no_access)
            else -> convertTree(Pass(ctx), srcRoot, dstRoot, only)
        }
        _state.update { it.copy(running = false, current = "", message = message) }
    }

    /** Devuelve el mensaje final. Recorre el árbol de origen, creando en destino las mismas subcarpetas. */
    private fun convertTree(pass: Pass, srcRoot: SafDir, dstRoot: SafDir, only: Set<String>?): String {
        fun chosen(path: List<String>, name: String) = only == null || NewMusicRules.key(path, name) in only
        // Primero se planea todo (una consulta por carpeta), para mostrar «3 de 12» desde el principio.
        val tasks = ArrayList<Task>()
        for (folder in folders(srcRoot)) {
            if (folder.sources.none { chosen(folder.path, it.name) }) continue
            val dst = ensureDir(dstRoot, folder.path) ?: continue
            // El plan se hace con toda la carpeta, para que los nombres de salida sean los mismos que en una pasada completa.
            val jobs = Mmpt2Naming.plan(folder.sources.map { it.name }, dst.names())
            val byName = folder.sources.associateBy { it.name }
            for (job in jobs) if (chosen(folder.path, job.source))
                tasks += Task(folder.dir.uri(byName.getValue(job.source)), dst, job)
        }
        _state.update { it.copy(total = tasks.size) }
        if (tasks.isEmpty()) return pass.ctx.words.getString(R.string.conv_empty)

        val queue = ConcurrentLinkedQueue(tasks)
        val workers = ConvertPace.workers(slow, Runtime.getRuntime().availableProcessors(), freeMemoryMb(pass.ctx), lowRam(pass.ctx))
        List(workers) { n ->
            thread(name = "stone-convertidor-$n") {
                while (!stopRequested) {
                    // Con «sin prisa» encendido a mitad de pasada, solo sigue el primero.
                    if (n > 0 && slow) { if (queue.isEmpty()) break; Thread.sleep(500); continue }
                    Process.setThreadPriority(if (slow) Process.THREAD_PRIORITY_BACKGROUND else Process.THREAD_PRIORITY_DEFAULT)
                    val task = queue.poll() ?: break
                    runTask(pass, task)
                    if (slow && queue.isNotEmpty() && !stopRequested) Thread.sleep(ConvertPace.SLOW_PAUSE_MS)
                }
            }
        }.forEach { it.join() }

        val base = pass.ctx.words.getString(
            if (stopRequested) R.string.conv_stopped else R.string.conv_done, pass.converted, pass.skipped, pass.failed)
        val done = if (pass.completed > 0) "$base " + pass.ctx.words.getQuantityString(
            R.plurals.conv_completed, pass.completed, pass.completed) else base
        return if (pass.failed > 0 && pass.lastError.isNotEmpty()) "$done ${pass.lastError}" else done
    }

    /** Lock de los videos: el decodificador y el codificador de imagen van de uno en uno. */
    private val videoLock = Any()

    private fun runTask(pass: Pass, task: Task) {
        val job = task.job
        synchronized(pass) { pass.started++; publish(pass, job.source) }
        when {
            job.skip && job.video -> synchronized(pass) { pass.skipped++ }
            // Convertido antes de que se guardaran etiquetas: se le añaden sin volver a convertir el audio.
            job.skip -> {
                val completion = completeOne(pass.ctx, task)
                synchronized(pass) { if (completion == Completion.DONE) pass.completed++ else pass.skipped++ }
            }
            else -> {
                val result = if (job.video) synchronized(videoLock) { convertVideo(pass, task) }
                    else convertOne(pass.ctx, task.source, task.dst, job.source, job.output)
                synchronized(pass) {
                    when {
                        result == null -> pass.converted++
                        result == ALREADY -> pass.skipped++
                        result == CANCELLED -> Unit
                        else -> { pass.failed++; pass.lastError = "${job.source}: ${MotorErrors.text(pass.ctx.words, result)}" }
                    }
                }
            }
        }
        synchronized(pass) { pass.done++; publish(pass, job.source) }
    }

    private fun publish(pass: Pass, current: String, file: Float = 0f) {
        _state.update {
            it.copy(index = pass.started, current = current, done = pass.done, converted = pass.converted,
                skipped = pass.skipped, completed = pass.completed, failed = pass.failed, lastError = pass.lastError, file = file)
        }
    }

    private fun freeMemoryMb(ctx: Context): Long = runCatching {
        val info = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java)!!.getMemoryInfo(info)
        info.availMem / (1024 * 1024)
    }.getOrDefault(0L)

    private fun lowRam(ctx: Context): Boolean =
        runCatching { ctx.getSystemService(ActivityManager::class.java)!!.isLowRamDevice }.getOrDefault(true)

    /**
     * Convierte un video a `.mmpt5`: el motor lee el MP4, decodifica la imagen y la vuelve a codificar con el códec
     * propio. Puede tardar varios minutos; «Detener» lo corta y borra el `.part`. Si el MP4 no trae imagen, sale su
     * sonido como `.mmpt2` (o se salta si ya existe). Null si salió bien, [ALREADY], [CANCELLED] o el motivo.
     */
    private fun convertVideo(pass: Pass, task: Task): String? {
        val ctx = pass.ctx
        val (dst, job) = task.dst to task.job
        val part = "${job.output}.part"
        dst.delete(part) // restos de una pasada interrumpida: son nuestros
        val target = dst.create(part) ?: return "no se pudo crear la salida"
        val inFd = ctx.contentResolver.openFileDescriptor(task.source, "r")?.detachFd()
            ?: run { dst.delete(part); return "no se pudo abrir el original" }
        val outFd = ctx.contentResolver.openFileDescriptor(target, "w")?.detachFd()
            ?: run { ParcelFileDescriptor.adoptFd(inFd).close(); dst.delete(part); return "no se pudo escribir la salida" }
        val json = runCatching {
            JSONObject(MotorNative.mmpt5Convert(inFd, outFd, Mmpt2Naming.displayTitleOf(job.source)) { perMille ->
                synchronized(pass) { publish(pass, job.source, perMille / 1000f) }
                !stopRequested
            })
        }.getOrElse { return fail(dst, part, "motor no responde") }
        if (!json.optBoolean("ok")) {
            dst.delete(part)
            return when {
                json.optBoolean("cancelled") -> CANCELLED
                json.optBoolean("noVideo") && job.audioExists -> ALREADY
                json.optBoolean("noVideo") -> convertOne(ctx, task.source, dst, job.source, job.audioOutput)
                else -> json.optString("error", "error desconocido")
            }
        }
        if (!dst.rename(part, job.output)) return fail(dst, part, "no se pudo dar el nombre final")
        return null
    }

    /** Carpetas de origen con música, la raíz primero y luego cada subcarpeta (una consulta por carpeta). */
    private fun folders(root: SafDir): List<Folder> {
        val out = ArrayList<Folder>()
        fun walk(dir: SafDir, path: List<String>, depth: Int) {
            val sources = dir.files().filter { Mmpt2Naming.isSource(it.name) }.sortedBy { it.name }
            if (sources.isNotEmpty()) out += Folder(path, dir, sources)
            if (depth < MAX_DEPTH) for (child in dir.dirs()) dir.dir(child.name)?.let { walk(it, path + child.name, depth + 1) }
        }
        walk(root, emptyList(), 0)
        return out
    }

    /** Carpeta de destino para [path] si ya existe (sin crearla). */
    private fun findDir(root: SafDir, path: List<String>): SafDir? =
        path.fold(root as SafDir?) { dir, name -> dir?.dir(name) }

    /** Carpeta de destino para [path], creándola si falta. */
    private fun ensureDir(root: SafDir, path: List<String>): SafDir? =
        path.fold(root as SafDir?) { dir, name -> dir?.ensureDir(name) }

    /** Convierte un original. Devuelve null si salió bien, o el motivo. */
    private fun convertOne(ctx: Context, source: Uri, dst: SafDir, name: String, output: String): String? {
        val part = "$output.part"
        dst.delete(part) // restos de una pasada interrumpida: son nuestros
        val target = dst.create(part) ?: return "no se pudo crear la salida"
        val inFd = ctx.contentResolver.openFileDescriptor(source, "r")?.detachFd()
            ?: run { dst.delete(part); return "no se pudo abrir el original" }
        val outFd = ctx.contentResolver.openFileDescriptor(target, "w")?.detachFd()
            ?: run { ParcelFileDescriptor.adoptFd(inFd).close(); dst.delete(part); return "no se pudo escribir la salida" }
        val json = runCatching {
            JSONObject(MotorNative.mmpt2Convert(inFd, Mmpt2Naming.extensionOf(name), outFd, Mmpt2Naming.displayTitleOf(name)))
        }.getOrElse { return fail(dst, part, "motor no responde") }
        if (!json.optBoolean("ok")) return fail(dst, part, json.optString("error", "error desconocido"))
        if (!dst.rename(part, output)) return fail(dst, part, "no se pudo dar el nombre final")
        return null
    }

    private enum class Completion { DONE, NOT_NEEDED, FAILED }

    /**
     * Si el `.mmpt2` de [task] se convirtió antes de que el convertidor guardara etiquetas, le añade las del original
     * (portada, letra, artista…) escribiendo un `.part` y sustituyéndolo al final; el audio no se toca. Un fallo deja
     * el archivo como estaba.
     */
    private fun completeOne(ctx: Context, task: Task): Completion {
        val (dst, output) = task.dst to task.job.output
        val current = dst.child(output)?.takeIf { !it.dir } ?: return Completion.NOT_NEEDED
        val info = Mmpt2Songs(ctx).info(dst.uri(current)) ?: return Completion.FAILED
        if (info.sourceRead) return Completion.NOT_NEEDED
        val part = "$output.part"
        dst.delete(part)
        val target = dst.create(part) ?: return Completion.FAILED
        val name = task.job.source
        val resolver = ctx.contentResolver
        val srcFd = resolver.openFileDescriptor(task.source, "r")?.detachFd() ?: run { dst.delete(part); return Completion.FAILED }
        val mmptFd = resolver.openFileDescriptor(dst.uri(current), "r")?.detachFd()
            ?: run { ParcelFileDescriptor.adoptFd(srcFd).close(); dst.delete(part); return Completion.FAILED }
        val outFd = resolver.openFileDescriptor(target, "w")?.detachFd() ?: run {
            ParcelFileDescriptor.adoptFd(srcFd).close(); ParcelFileDescriptor.adoptFd(mmptFd).close()
            dst.delete(part); return Completion.FAILED
        }
        val ok = runCatching {
            JSONObject(MotorNative.mmpt2Complete(srcFd, mmptFd, outFd,
                Mmpt2Naming.displayTitleOf(name))).optBoolean("ok")
        }.getOrDefault(false)
        if (!ok) { dst.delete(part); return Completion.FAILED }
        // El nuevo ya está entero: el viejo se aparta, el nuevo toma su nombre y el viejo se borra solo al final.
        val folder = object : SafeSwap.Folder {
            override fun delete(name: String) = dst.delete(name)
            override fun rename(name: String, to: String) = dst.rename(name, to)
        }
        if (!SafeSwap.replace(folder, output, part)) return Completion.FAILED
        return Completion.DONE
    }

    private const val ALREADY = "\u0000ya"
    private const val CANCELLED = "\u0000cancelado"
    /** Tope de subcarpetas, por si un enlace hace un ciclo. */
    private const val MAX_DEPTH = 12

    private fun fail(dst: SafDir, part: String, reason: String): String {
        dst.delete(part)
        return reason
    }
}
