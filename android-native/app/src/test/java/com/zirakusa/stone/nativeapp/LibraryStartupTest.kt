package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryCache
import com.zirakusa.stone.nativeapp.data.library.scan.LibraryRepository
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Abrir Stone muestra enseguida lo último que se supo: las `.mmpt2` de la carpeta del convertidor salen del índice
 * guardado, sin recorrer la carpeta (con unas 200 canciones eso tardaba unos 30 s en el teléfono).
 */
@RunWith(RobolectricTestRunner::class)
class LibraryStartupTest {
    @Test fun al_abrir_las_mmpt2_salen_del_indice_guardado_sin_leer_la_carpeta() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Una carpeta que nadie sirve: si Stone la recorriera al abrir, no encontraría nada.
        StoneSettingsStore(context).setConvertDestination("content://nadie.sirve.esto/tree/primary%3AStone")
        val song = Song("content://nadie.sirve.esto/tree/primary%3AStone/document/primary%3AStone%2FAlone.mmpt2",
            "Alone", "Alan Walker", "Single", "Stone", 161_000, 4_200_000, 1_700_000_000_000, genre = "Electrónica")
        LibraryCache(context).write("motor://mmpt2", listOf(song))

        val shown = LibraryRepository(context).cached().songs

        assertEquals(listOf(song.uri), shown.map { it.uri })
        assertEquals("Electrónica", shown.single().genre) // el índice guarda también el género
    }

    @Test fun sin_carpeta_del_convertidor_no_se_muestra_un_indice_viejo() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        StoneSettingsStore(context).setConvertDestination("")
        LibraryCache(context).write("motor://mmpt2", listOf(Song("content://x/a.mmpt2", "A", "B", "C", "D", 1, 1, 1)))
        assertEquals(emptyList<Song>(), LibraryRepository(context).cached().songs)
    }
}
