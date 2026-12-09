package com.zirakusa.stone.nativeapp.data.library.convert

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document

/**
 * Una carpeta elegida con el selector de Android. Lista su contenido una sola vez y lo mantiene al día,
 * para no volver a recorrerla en cada canción. Todo se escribe como `.part` y se renombra al terminar.
 */
internal class SafFolder(private val resolver: ContentResolver, private val tree: Uri, private val uri: Uri) {
    private val names: MutableMap<String, Uri> by lazy {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(uri))
        val found = mutableMapOf<String, Uri>()
        resolver.query(children, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { while (it.moveToNext()) found[it.getString(1).orEmpty()] = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0)) }
        found
    }

    /** Subcarpeta oculta con `.nomedia`, para que las galerías no muestren su contenido. */
    fun childFolder(name: String): SafFolder? = runCatching {
        val dir = names[name] ?: DocumentsContract.createDocument(resolver, uri, Document.MIME_TYPE_DIR, name)
            ?.also { names[name] = it }
        dir?.let { SafFolder(resolver, tree, it) }?.also { folder ->
            if (".nomedia" !in folder.names) folder.create(".nomedia")
        }
    }.getOrNull()

    /** El archivo `name` de esta carpeta, si existe. */
    fun uri(name: String): Uri? = names[name]

    fun readText(name: String): String? = names[name]?.let { file ->
        runCatching { resolver.openInputStream(file)?.bufferedReader()?.use { it.readText() } }.getOrNull()
    }

    /** Crea `<name>.part` vacío (borrando uno anterior a medias) para escribir en él. */
    fun createPart(name: String): Uri? {
        names.remove("$name.part")?.let { discard(it) }
        return create("$name.part")
    }

    /** Sustituye `name` por la parte ya escrita. */
    fun commitPart(part: Uri, name: String): Boolean {
        names.remove(name)?.let { discard(it) }
        val renamed = runCatching { DocumentsContract.renameDocument(resolver, part, name) }.getOrNull() ?: return false
        names.values.remove(part)
        names[name] = renamed
        return true
    }

    fun writeBytes(name: String, bytes: ByteArray) {
        val part = createPart(name) ?: return
        val written = runCatching { resolver.openOutputStream(part, "wt")?.use { it.write(bytes) } != null }.getOrDefault(false)
        if (!written || !commitPart(part, name)) discard(part)
    }

    fun discard(file: Uri) {
        names.values.remove(file)
        runCatching { DocumentsContract.deleteDocument(resolver, file) }
    }

    private fun create(name: String): Uri? =
        runCatching { DocumentsContract.createDocument(resolver, uri, BINARY, name) }.getOrNull()?.also { names[name] = it }

    private companion object {
        const val BINARY = "application/octet-stream"
    }
}
