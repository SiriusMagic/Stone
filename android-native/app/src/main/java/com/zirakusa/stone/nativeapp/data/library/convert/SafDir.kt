package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/**
 * Una carpeta de un árbol SAF leída con **una** consulta: nombre → documento. Sustituye a `DocumentFile.findFile` y a
 * `listFiles().name`, que preguntan a Android una vez por cada archivo de la carpeta: con cientos de canciones en el
 * destino, cada conversión repasaba la carpeta entera y la pasada se volvía cuadrática. Crear, renombrar y borrar
 * mantienen la lista al día. Seguro entre hilos (el convertidor trabaja con dos canciones a la vez).
 */
internal class SafDir private constructor(private val resolver: ContentResolver, private val tree: Uri, val id: String) {
    class Child(val id: String, val name: String, val dir: Boolean)

    private val children = LinkedHashMap<String, Child>()
    private val self: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    fun uri(child: Child): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, child.id)

    @Synchronized fun names(): Set<String> = children.keys.toSet()
    @Synchronized fun files(): List<Child> = children.values.filterNot { it.dir }
    @Synchronized fun dirs(): List<Child> = children.values.filter { it.dir }
    @Synchronized fun child(name: String): Child? = children[name]

    /** La subcarpeta [name] si ya existe (sin crearla). */
    fun dir(name: String): SafDir? = child(name)?.takeIf { it.dir }?.let { open(resolver, tree, it.id) }

    /** La subcarpeta [name], creándola si falta. */
    @Synchronized fun ensureDir(name: String): SafDir? {
        children[name]?.let { return if (it.dir) open(resolver, tree, it.id) else null }
        val uri = runCatching { DocumentsContract.createDocument(resolver, self, Document.MIME_TYPE_DIR, name) }.getOrNull()
            ?: return null
        val child = Child(DocumentsContract.getDocumentId(uri), name, true)
        children[name] = child
        return open(resolver, tree, child.id)
    }

    /** Crea el archivo vacío [name] y devuelve su dirección, o null. */
    @Synchronized fun create(name: String): Uri? {
        val uri = runCatching { DocumentsContract.createDocument(resolver, self, "application/octet-stream", name) }.getOrNull()
            ?: return null
        children[name] = Child(DocumentsContract.getDocumentId(uri), name, false)
        return uri
    }

    /** Borra [name]; true si ya no está. */
    @Synchronized fun delete(name: String): Boolean {
        val child = children[name] ?: return true
        val ok = runCatching { DocumentsContract.deleteDocument(resolver, uri(child)) }.getOrDefault(false)
        if (ok) children.remove(name)
        return ok
    }

    /** Cambia el nombre de [name] a [to]; false si no se pudo (el archivo queda como estaba). */
    @Synchronized fun rename(name: String, to: String): Boolean {
        val child = children[name] ?: return false
        val renamed = runCatching { DocumentsContract.renameDocument(resolver, uri(child), to) }.getOrNull() ?: return false
        children.remove(name)
        children[to] = Child(DocumentsContract.getDocumentId(renamed), to, child.dir)
        return true
    }

    private fun load(): Boolean = runCatching {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)!!.use { c ->
            while (c.moveToNext()) {
                val childId = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                children[name] = Child(childId, name, c.getString(2) == Document.MIME_TYPE_DIR)
            }
        }
        true
    }.getOrDefault(false)

    companion object {
        /** La raíz del árbol [tree] (un `content://…/tree/…` elegido por la persona), o null si no se puede leer. */
        fun root(resolver: ContentResolver, tree: Uri): SafDir? =
            runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.let { open(resolver, tree, it) }

        private fun open(resolver: ContentResolver, tree: Uri, id: String): SafDir? =
            SafDir(resolver, tree, id).takeIf { it.load() }
    }
}

/** Cuántas canciones convertir a la vez y con qué calma. Reglas puras, con pruebas. */
object ConvertPace {
    /** Pausa entre canciones con «Convertir sin prisa»: el teléfono va fresco y el resto de apps, fluidas. */
    const val SLOW_PAUSE_MS = 1500L

    /**
     * El codificador ya usa todos los núcleos con cada canción; una segunda a la vez aprovecha el tiempo en que la
     * primera se lee, se decodifica (un solo núcleo) y se escribe. Cada canción ocupa unos cientos de MB mientras se
     * convierte, así que solo hay dos con 4 núcleos o más y memoria libre de sobra. «Sin prisa»: siempre una.
     */
    fun workers(slow: Boolean, cores: Int, freeMemoryMb: Long, lowRam: Boolean): Int =
        if (slow || lowRam || cores < 4 || freeMemoryMb < 1024) 1 else 2
}
