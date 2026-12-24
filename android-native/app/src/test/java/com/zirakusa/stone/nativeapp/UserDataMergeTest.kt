package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.library.user.LibraryUserStore
import com.zirakusa.stone.nativeapp.data.library.user.SongDispositionStore
import com.zirakusa.stone.nativeapp.data.library.user.TwinInheritance
import com.zirakusa.stone.nativeapp.data.persistence.StoneBackup
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** «Traer de Stone Lite» suma lo de una copia sin quitar ni pisar nada, y una conversión hereda lo de su original. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UserDataMergeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = StoneDatabase.get(context)
    private val users = LibraryUserStore(context)
    private val backup = StoneBackup(context)
    private fun id(n: Int) = "local:content://media/external/audio/media/$n"

    @Before fun clean() = db.clearAll()

    /** Una copia como la que guarda Stone Lite: mismo formato, sus mismas claves. */
    private fun lite(entries: Map<String, String>) = backup.parse(JSONObject().put("format", "stone-backup").put("version", 1)
        .put("app", "1.0.1").put("entries", JSONObject(entries)).toString())

    private fun list(id: String, name: String, vararg songs: String) =
        JSONObject().put("id", id).put("name", name).put("songIds", JSONArray(songs.toList()))

    @Test fun bringsWhatIsMissingAndKeepsWhatStoneHas() {
        users.createPlaylist("Rock", listOf(id(1)))
        db.putString("favorites", JSONArray(listOf(id(1))).toString())
        db.putString("lyrics", JSONObject().put(id(1), "la mía").toString())
        repeat(5) { users.recordPlay(id(1)) }
        StoneSettingsStore(context).setTheme("ocean")
        SongDispositionStore(context).show(id(4), recording = true)
        val copy = lite(mapOf(
            "library.playlists" to JSONArray().put(list("l1", "rock", id(1), id(2))).put(list("l2", "Viaje", id(3))).toString(),
            "favorites" to JSONArray(listOf(id(1), id(2))).toString(),
            "library.count:${id(1)}" to "2", "library.count:${id(2)}" to "7",
            "disposition.hidden" to JSONArray(listOf("1700|${id(3)}", "1700|${id(4)}")).toString(),
            "lyrics" to JSONObject().put(id(1), "otra").put(id(2), "nueva").toString()))
        val preview = backup.preview(copy).report
        assertEquals("ver lo que traería no guarda nada", setOf(id(1)), users.favoriteIds())
        assertEquals(preview, backup.merge(copy))
        assertEquals(listOf(2, 1, 1, 1, 1), listOf(preview.playlists, preview.favorites, preview.counters, preview.hidden, preview.lyrics))

        assertEquals(listOf("Rock", "Viaje"), users.playlists().map { it.name })
        assertEquals(listOf(id(1), id(2)), users.playlists()[0].songIds)
        assertEquals(setOf(id(1), id(2)), users.favoriteIds())
        assertEquals(5, users.playCount(id(1))); assertEquals(7, users.playCount(id(2)))
        assertEquals("lo que la persona decidió en Stone manda", setOf(id(3)), SongDispositionStore(context).hiddenIds())
        val lyrics = JSONObject(db.getString("lyrics")!!)
        assertEquals("la mía", lyrics.getString(id(1))); assertEquals("nueva", lyrics.getString(id(2)))
        assertEquals("ocean", StoneSettingsStore(context).read().theme)
        assertEquals("repetirlo no suma nada", 0, backup.merge(copy).total)
        assertEquals(5, users.playCount(id(1)))
    }

    @Test fun hostileCopiesBringNothingStrange() {
        val copy = lite(mapOf(
            "library.playlists" to JSONArray().put(list("x", "Mala", "local:javascript:1", "../../etc/passwd", id(1)))
                .put(JSONObject().put("id", 7).put("name", "sin id")).put("texto").put(list("y", "\u0000\n ")).toString(),
            "favorites" to """[1, null, "", "http://x/1", {"a":1}]""",
            "library.count:${id(1)}" to "-4", "library.count:${id(2)}" to "999999999999", "library.count:otra" to "3",
            "disposition.hidden" to """["sin-fecha", "x|${id(1)}"]""", "lyrics" to "[]",
            "disposition.deleted" to """["1|${id(1)}"]"""))
        val report = backup.merge(copy)
        assertEquals(listOf(1, 0, 0, 0, 0), listOf(report.playlists, report.favorites, report.counters, report.hidden, report.lyrics))
        assertEquals(listOf(id(1)), users.playlists().single().songIds)
        assertTrue("la papelera no se trae", SongDispositionStore(context).deletedIds().isEmpty())
        listOf("", "{", "[]", """{"format":"otra","version":1,"entries":{}}""").forEach {
            assertThrows(it, StoneBackup.InvalidBackup::class.java) { backup.parse(it) }
        }
        db.putString("favorites", JSONArray(listOf("raro")).toString())
        backup.merge(lite(mapOf("favorites" to JSONArray(listOf(id(9))).toString())))
        assertEquals("lo que Stone ya tenía se respeta tal cual", setOf("raro", id(9)), users.favoriteIds())
    }

    @Test fun aConversionInheritsItsOriginalOnceOnly() {
        val original = id(1); val twin = "local:content://t/a.mmpt2"
        db.putString("favorites", JSONArray(listOf(original)).toString())
        db.putString("lyrics", JSONObject().put(original, "la").toString())
        users.createPlaylist("Rock", listOf(original, id(2))); repeat(3) { users.recordPlay(original) }
        val twins = TwinInheritance(context)
        assertTrue(twins.apply(mapOf(original to twin)))
        assertEquals(setOf(original, twin), users.favoriteIds())
        assertEquals(listOf(original, twin, id(2)), users.playlists().single().songIds)
        assertEquals(3, users.playCount(twin)); assertEquals("la", JSONObject(db.getString("lyrics")!!).getString(twin))
        // La persona la quita de favoritas: la siguiente apertura no la devuelve.
        db.putString("favorites", JSONArray(listOf(original)).toString())
        assertFalse(twins.apply(mapOf(original to twin)))
        assertEquals(setOf(original), users.favoriteIds())
        // Salvo que lleguen datos nuevos de ese original desde Stone Lite.
        twins.forget(setOf(original))
        assertTrue(twins.apply(mapOf(original to twin)))
        assertEquals(setOf(original, twin), users.favoriteIds())
    }
}
