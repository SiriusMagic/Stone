package com.zirakusa.stone.nativeapp

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryCache
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * Abrir Stone muestra enseguida lo último que se supo: las `.mmpt2` de la carpeta del convertidor salen del índice
 * guardado, sin recorrer la carpeta. La carpeta se revisa aparte y lo hallado queda guardado aunque se cierre Stone.
 */
@RunWith(RobolectricTestRunner::class)
class LibraryStartupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tree = "content://$AUTHORITY/tree/raiz"
    private val songUri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), "raiz/Alone.mmpt2").toString()
    private val song = Song(songUri, "Alone", "Alan Walker", "Single", "", 161_000, 4_200_000, 1_700_000_000_000,
        genre = "Electrónica")

    @Before fun setUp() {
        FakeTree.files = mutableMapOf("raiz/Alone.mmpt2" to (song.size to song.modifiedMs))
        FakeTree.queries = 0
        Robolectric.setupContentProvider(FakeTree::class.java, AUTHORITY)
    }

    @Test fun al_abrir_las_mmpt2_salen_del_indice_guardado_sin_leer_la_carpeta() = runBlocking {
        StoneSettingsStore(context).setConvertDestination(tree)
        LibraryCache(context).write("motor://mmpt2", listOf(song))

        val shown = LibraryRepository(context).cached().songs

        assertEquals(listOf(song.uri), shown.map { it.uri })
        assertEquals("Electrónica", shown.single().genre) // el índice guarda también el género
        assertEquals("abrir no consulta la carpeta", 0, FakeTree.queries)
    }

    @Test fun una_cancion_sin_cambios_no_se_vuelve_a_abrir() = runBlocking {
        StoneSettingsStore(context).setConvertDestination(tree)
        LibraryCache(context).write("motor://mmpt2", listOf(song))

        assertFalse(LibraryRepository(context).refreshMotor()) // nada cambió
        assertEquals(1, FakeTree.queries) // una sola consulta para la carpeta entera
        assertEquals(listOf(song.uri), LibraryCache(context).read("motor://mmpt2").map { it.uri })
    }

    @Test fun si_la_carpeta_no_se_puede_leer_se_conserva_el_indice() = runBlocking {
        StoneSettingsStore(context).setConvertDestination("content://nadie.sirve.esto/tree/raiz")
        LibraryCache(context).write("motor://mmpt2", listOf(song))

        assertFalse(LibraryRepository(context).refreshMotor())
        assertEquals(listOf(song.uri), LibraryRepository(context).cached().songs.map { it.uri })
    }

    @Test fun lo_que_ya_no_esta_en_la_carpeta_se_quita() = runBlocking {
        StoneSettingsStore(context).setConvertDestination(tree)
        LibraryCache(context).write("motor://mmpt2", listOf(song))
        FakeTree.files.clear()

        assertTrue(LibraryRepository(context).refreshMotor())
        assertEquals(emptyList<Song>(), LibraryRepository(context).cached().songs)
    }

    @Test fun sin_carpeta_del_convertidor_no_se_muestra_un_indice_viejo() = runBlocking {
        StoneSettingsStore(context).setConvertDestination("")
        LibraryCache(context).write("motor://mmpt2", listOf(song))
        assertEquals(emptyList<Song>(), LibraryRepository(context).cached().songs)
    }

    /** Carpeta SAF de mentira: una sola carpeta «raiz» con los archivos de [files] (id → tamaño y fecha). */
    class FakeTree : ContentProvider() {
        companion object {
            var files = mutableMapOf<String, Pair<Long, Long>>()
            var queries = 0
        }

        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
            queries++
            val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
            return MatrixCursor(columns).apply {
                files.forEach { (id, facts) ->
                    addRow(columns.map { column -> when (column) {
                        Document.COLUMN_DOCUMENT_ID -> id
                        Document.COLUMN_DISPLAY_NAME -> id.substringAfterLast('/')
                        Document.COLUMN_MIME_TYPE -> "application/octet-stream"
                        Document.COLUMN_SIZE -> facts.first
                        Document.COLUMN_LAST_MODIFIED -> facts.second
                        else -> null
                    } })
                }
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
    }

    private companion object { const val AUTHORITY = "stone.prueba.carpeta" }
}
