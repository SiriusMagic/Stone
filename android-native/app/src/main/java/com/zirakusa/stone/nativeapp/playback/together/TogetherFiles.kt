package com.zirakusa.stone.nativeapp.playback.together

import android.content.Context
import android.os.StatFs
import androidx.core.net.toUri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Las copias prestadas de «Escuchar juntos»: viven en la caché, se llaman como su huella y se borran al salir. Nunca entran
 * en la biblioteca. Todo aquí va fuera del hilo principal.
 */
internal class TogetherFiles(context: Context, session: String = System.nanoTime().toString()) {
    /** Lo que identifica una canción en cualquier teléfono: la huella de sus bytes. */
    data class Print(val key: String, val size: Long)

    private val resolver = context.applicationContext.contentResolver
    private val all = File(context.applicationContext.cacheDir, "juntos")
    val dir = File(all, session)

    fun clear() { dir.deleteRecursively() }
    /** Lo que dejó otra vez, si Stone se cerró a mitad. */
    fun sweep() { all.listFiles()?.filter { it != dir }?.forEach { it.deleteRecursively() } }
    fun file(key: String) = File(dir, key)
    fun openInput(uri: String): InputStream? = runCatching { resolver.openInputStream(uri.toUri()) }.getOrNull()

    /** La huella de [uri]; null si no se puede leer, está vacía o pasa de [MAX_BYTES]. */
    fun print(uri: String): Print? = runCatching {
        openInput(uri)?.use { input -> pass(input, null, MAX_BYTES) }?.takeIf { it.size > 0 }
    }.getOrNull()

    /** Copia [uri] aquí (la canción que ofrece un invitado). Null como en [print], o si no hay sitio. */
    fun adopt(uri: String): Print? {
        val part = part("propia") ?: return null
        return runCatching {
            val print = openInput(uri)?.use { input -> part.outputStream().use { pass(input, it::write, MAX_BYTES) } }
            print?.takeIf { it.size > 0 && part.renameTo(file(it.key)) }
        }.getOrNull().also { part.delete() }
    }

    /** Recibe [key] de otro teléfono. Solo vale si llega entera, mide [size] y su huella es la prometida. */
    fun receive(key: String, size: Long, input: InputStream, moving: () -> Unit): Boolean {
        val part = part(key) ?: return false
        return try {
            if (StatFs(dir.path).availableBytes < size + KEEP_FREE) return false
            val print = input.use { from -> part.outputStream().use { to -> pass(from, { b, o, n -> to.write(b, o, n); moving() }, size) } }
            print == Print(key, size) && part.renameTo(file(key))
        } catch (_: Exception) { false } finally { part.delete() }
    }

    private fun part(name: String): File? = runCatching { dir.mkdirs(); File.createTempFile(name, ".parte", dir) }.getOrNull()

    /** Lee todo, escribe si hace falta y saca la huella. Null en cuanto pasa de [limit]. */
    private fun pass(input: InputStream, write: ((ByteArray, Int, Int) -> Unit)?, limit: Long): Print? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > limit) return null
            digest.update(buffer, 0, n)
            write?.invoke(buffer, 0, n)
        }
        return Print(digest.digest().take(16).joinToString("") { "%02x".format(it) }, total)
    }

    companion object {
        /** Igual que `CANCION_MAX` en `motor/src/juntos/mensaje.rs`. */
        const val MAX_BYTES = 200L * 1024 * 1024
        /** Lo que siempre se deja libre en el teléfono. */
        const val KEEP_FREE = 200L * 1024 * 1024
    }
}
