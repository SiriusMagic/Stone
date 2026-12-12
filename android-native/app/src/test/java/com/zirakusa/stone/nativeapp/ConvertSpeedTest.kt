package com.zirakusa.stone.nativeapp

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.library.convert.ConvertPace
import com.zirakusa.stone.nativeapp.data.library.convert.SafDir
import com.zirakusa.stone.nativeapp.ui.components.FloatingHeart
import com.zirakusa.stone.nativeapp.ui.components.SegmentBarRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

/** Convertidor más rápido (SafDir, ritmo), barra de segmentos y corazón con estallido. */
@RunWith(RobolectricTestRunner::class)
class ConvertSpeedTest {
    private val resolver = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
    private val tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "raiz")

    @Before fun setUp() {
        Robolectric.setupContentProvider(FakeDocs::class.java, AUTHORITY)
        FakeDocs.docs.clear()
        FakeDocs.queries = 0
        FakeDocs.docs["raiz"] = Doc("raiz", "", "", Document.MIME_TYPE_DIR)
    }

    @Test fun twoSongsAtATimeOnlyWhenThePhoneCan() {
        assertEquals(2, ConvertPace.workers(slow = false, cores = 8, freeMemoryMb = 3000, lowRam = false))
        assertEquals(1, ConvertPace.workers(slow = true, cores = 8, freeMemoryMb = 3000, lowRam = false))
        assertEquals(1, ConvertPace.workers(slow = false, cores = 2, freeMemoryMb = 3000, lowRam = false))
        assertEquals(1, ConvertPace.workers(slow = false, cores = 8, freeMemoryMb = 600, lowRam = false))
        assertEquals(1, ConvertPace.workers(slow = false, cores = 8, freeMemoryMb = 3000, lowRam = true))
    }

    @Test fun aFolderIsReadWithOneQueryHoweverManySongs() {
        repeat(300) { add("raiz", "c$it.mmpt2") }
        val dir = SafDir.root(resolver, tree)!!
        repeat(300) { assertNotNull(dir.child("c$it.mmpt2")) }
        assertNull(dir.child("otra.mmpt2"))
        // Antes, DocumentFile.findFile preguntaba por cada archivo: 300 consultas por canción convertida.
        assertEquals(1, FakeDocs.queries)
    }

    @Test fun createRenameAndDeleteKeepTheListRight() {
        val dir = SafDir.root(resolver, tree)!!
        val rock = dir.ensureDir("Rock")!!
        assertTrue(dir.child("Rock")!!.dir)
        assertNotNull(rock.create("a.mmpt2.part"))
        assertTrue(rock.rename("a.mmpt2.part", "a.mmpt2"))
        assertEquals(setOf("a.mmpt2"), rock.names())
        assertEquals(listOf("a.mmpt2"), FakeDocs.docs.values.filter { it.parent == rock.id }.map { it.name })
        assertTrue(rock.delete("a.mmpt2"))
        assertTrue(rock.names().isEmpty())
        assertTrue(FakeDocs.docs.values.none { it.parent == rock.id })
        // La misma carpeta no se crea dos veces.
        assertEquals(rock.id, dir.ensureDir("Rock")!!.id)
        assertFalse(rock.rename("no-existe", "x"))
    }

    @Test fun theBarNeverClaimsMoreThanWasDone() {
        assertEquals(1, SegmentBarRules.fixedFor(0f, 20))
        assertEquals(9, SegmentBarRules.fixedFor(0.49f, 20))
        assertEquals(20, SegmentBarRules.fixedFor(1f, 20))
        assertEquals(20, SegmentBarRules.fixedFor(3f, 20))
        assertEquals(18, SegmentBarRules.waitingCap(20))
        assertEquals(listOf(3, 4, 2, 3), (0..3).map { SegmentBarRules.burstSpan(it, 5, 20) })
        assertEquals(1, SegmentBarRules.burstSpan(1, 19, 20))
        assertEquals(0, SegmentBarRules.burstSpan(0, 20, 20))
        assertTrue(SegmentBarRules.burstAlpha(0, 3, 1f) > SegmentBarRules.burstAlpha(2, 3, 1f))
        assertEquals(0f, SegmentBarRules.burstAlpha(0, 3, 0f))
    }

    @Test fun theHeartsFlyUpAndFade() {
        val hearts = FloatingHeart.burst(Random(7))
        assertEquals(10, hearts.size)
        assertTrue(hearts.all { it.vy < 0 })
        val one = hearts.first()
        val steps = generateSequence { one.step() }.takeWhile { it }.count()
        assertEquals(one.maxAge - 1, steps)
        assertTrue(one.alpha in 0f..0.1f)
    }

    private fun add(parent: String, name: String) {
        val id = "$parent/$name"
        FakeDocs.docs[id] = Doc(id, parent, name, "application/octet-stream")
    }

    data class Doc(val id: String, val parent: String, val name: String, val mime: String)

    /** Un proveedor de documentos mínimo: consulta los hijos y atiende crear, renombrar y borrar. */
    class FakeDocs : ContentProvider() {
        companion object {
            val docs = LinkedHashMap<String, Doc>()
            var queries = 0
        }

        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
            queries++
            val parent = DocumentsContract.getDocumentId(uri)
            val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
            return MatrixCursor(columns).apply {
                docs.values.filter { it.parent == parent }.forEach { doc ->
                    addRow(columns.map { when (it) {
                        Document.COLUMN_DOCUMENT_ID -> doc.id
                        Document.COLUMN_DISPLAY_NAME -> doc.name
                        Document.COLUMN_MIME_TYPE -> doc.mime
                        else -> null
                    } })
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            val target = extras?.getParcelable<Uri>(EXTRA_URI) ?: return null
            val id = DocumentsContract.getDocumentId(target)
            val treeUri = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "raiz")
            return when (method) {
                "android:createDocument" -> {
                    val name = extras.getString(Document.COLUMN_DISPLAY_NAME)!!
                    val doc = Doc("$id/$name", id, name, extras.getString(Document.COLUMN_MIME_TYPE)!!)
                    docs[doc.id] = doc
                    Bundle().apply { putParcelable(EXTRA_URI, DocumentsContract.buildDocumentUriUsingTree(treeUri, doc.id)) }
                }
                "android:renameDocument" -> {
                    val doc = docs.remove(id) ?: return null
                    val name = extras.getString(Document.COLUMN_DISPLAY_NAME)!!
                    val renamed = doc.copy(id = "${doc.parent}/$name", name = name)
                    docs[renamed.id] = renamed
                    Bundle().apply { putParcelable(EXTRA_URI, DocumentsContract.buildDocumentUriUsingTree(treeUri, renamed.id)) }
                }
                "android:deleteDocument" -> { docs.remove(id); Bundle() }
                else -> null
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private companion object {
        const val AUTHORITY = "stone.prueba.documentos"
        /** `DocumentsContract.EXTRA_URI` (oculta en el SDK). */
        const val EXTRA_URI = "uri"
    }
}
