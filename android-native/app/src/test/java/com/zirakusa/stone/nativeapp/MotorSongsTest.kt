package com.zirakusa.stone.nativeapp

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.convert.MotorSongs
import com.zirakusa.stone.nativeapp.data.library.scan.SongJson
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Borrar una canción en Stone también esconde (y al eliminar, olvida) su copia convertida. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MotorSongsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun store(): MotorSongs {
        val copy = { source: String, name: String -> JSONObject().put("source", source)
            .put("song", SongJson.toJson(Song("content://dest/$name.mpt4", name, "", "", "Gosbi", 1000, 10, 0))) }
        File(context.filesDir, "motor-library.json").writeText(
            JSONArray(listOf(copy("content://music/a.mp3", "A"), copy("content://music/b.mp3", "B"))).toString())
        return MotorSongs(context)
    }

    @Test fun copiesOfDeletedOriginalsStayHidden() {
        val songs = store().songs(emptySet(), setOf("local:content://music/a.mp3"))
        assertEquals(listOf("B"), songs.map { it.title })
    }

    @Test fun copiesWhoseOriginalIsInTheLibraryAreNotRepeated() {
        assertEquals(listOf("A"), store().songs(setOf("content://music/b.mp3")).map { it.title })
    }

    @Test fun forgettingAnOriginalReturnsItsCopyOnce() {
        val songs = store()
        assertEquals("content://dest/A.mpt4", songs.forget("content://music/a.mp3"))
        assertNull(songs.forget("content://music/a.mp3"))
        assertEquals(listOf("B"), songs.songs(emptySet()).map { it.title })
    }
}
