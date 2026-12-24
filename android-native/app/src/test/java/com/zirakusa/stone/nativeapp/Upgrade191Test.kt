package com.zirakusa.stone.nativeapp

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import com.zirakusa.stone.nativeapp.data.library.user.LibraryUserStore
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Actualizar desde Stone 1.9.1 no pierde nada. Los archivos de `resources/stone-1.9.1` (base de datos, índices y
 * preferencias) los escribió el código de la 1.9.1, con sus propias clases, en una prueba suya.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Upgrade191Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val instance = StoneDatabase::class.java.getDeclaredField("instance").apply { isAccessible = true }

    @Before fun install191() {
        val root = File(javaClass.getResource("/stone-1.9.1")!!.toURI())
        reopen()
        context.getDatabasePath(DB).also { target -> target.parentFile!!.listFiles().orEmpty().forEach(File::delete); File(root, DB).copyTo(target, true) }
        File(root, "library-indices").copyRecursively(File(context.filesDir, "library-indices"), true)
        File(root, "shared_prefs").copyRecursively(File(context.dataDir, "shared_prefs"), true)
    }

    @After fun reopen() { (instance.get(null) as StoneDatabase?)?.close(); instance.set(null, null) }

    @Test fun theLibraryAndEverythingThePersonDidAreThere() = runBlocking {
        val repository = LibraryRepository(context); val users = LibraryUserStore(context)
        assertEquals(listOf(TREE), repository.folders)
        val library = repository.cached()
        assertEquals(listOf("Alba", "Brisa", "Clip", "Convertida"), library.songs.map { it.title }.sorted())
        assertEquals(listOf("Oculta"), library.hiddenSongs.map { it.title })
        assertEquals("Folk", library.songs.first { it.title == "Alba" }.genre)
        assertTrue(library.songs.first { it.title == "Clip" }.isVideo)

        val byId = library.songs.associateBy { it.id }
        assertEquals("Viaje", users.playlists().single().name)
        assertEquals(listOf("Brisa", "Alba", "Convertida"), users.playlists().single().songIds.map { byId.getValue(it).title })
        assertEquals(setOf("Alba", "Convertida"), users.favoriteIds().map { byId.getValue(it).title }.toSet())
        assertEquals(mapOf("Alba" to 3, "Convertida" to 1), users.playCounts(library.songs).filterValues { it > 0 }.mapKeys { byId.getValue(it.key).title })
        assertEquals("[00:01.00]Hola", JSONObject(StoneDatabase.get(context).getString("lyrics")!!).getString(byId.values.first { it.title == "Alba" }.id))
        assertEquals("ocean", StoneSettingsStore(context).read().theme)
        assertTrue(StoneSettingsStore(context).convertDestination().endsWith("tree/primary%3AStone"))
        assertTrue("falta recorrer una vez las carpetas por los MP3, FLAC…", repository.outdated())
    }

    @Test fun theFirstScanAddsTheOtherFormatsWithoutTouchingWhatWasKnown() = runBlocking {
        listOf("Alba.mmpt2", "Brisa.mmpt2", "Clip.mmpt5", "Oculta.mmpt2").forEach { Folder.files[it] = 4_000_000L + it.length }
        Folder.files += mapOf("Nueva.mp3" to 3_000_000L, "Otra.flac" to 9_000_000L, "Peli.mkv" to 90_000_000L, "nota.txt" to 10L)
        Robolectric.setupContentProvider(Folder::class.java, "com.android.externalstorage.documents")
        context.contentResolver.takePersistableUriPermission(Uri.parse(TREE), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val repository = LibraryRepository(context)
        val before = repository.cached().songs.associateBy { it.uri }
        val library = repository.refresh(manual = true)
        assertNotNull(library); assertEquals(emptyList<String>(), library!!.unreadable)
        assertEquals(listOf("Alba", "Brisa", "Clip", "Convertida", "Nueva", "Otra", "Peli"), library.songs.map { it.title }.sorted())
        before.forEach { (uri, song) -> assertEquals("mismo id: listas y favoritas siguen valiendo", song.id, library.songs.first { it.uri == uri }.id) }
        assertTrue(library.songs.first { it.title == "Peli" }.isVideo)
        assertEquals("Viaje", LibraryUserStore(context).playlists().single().name)
        assertFalse("no se repite en cada apertura", repository.outdated())
    }

    class Folder : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor {
            val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID)
            return MatrixCursor(columns).apply {
                files.forEach { (name, size) -> addRow(columns.map { column -> when (column) {
                    Document.COLUMN_DOCUMENT_ID -> "primary:Music/$name"
                    Document.COLUMN_DISPLAY_NAME -> name
                    Document.COLUMN_MIME_TYPE -> "application/octet-stream"
                    Document.COLUMN_SIZE -> size
                    Document.COLUMN_LAST_MODIFIED -> 1_700_000_000_000
                    else -> null
                } }) }
            }
        }
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
        companion object { val files = LinkedHashMap<String, Long>() }
    }

    private companion object {
        const val DB = "stone-user-data.db"
        const val TREE = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
    }
}
