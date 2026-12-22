package com.zirakusa.stone.nativeapp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zirakusa.stone.nativeapp.data.library.user.LibraryUserStore
import com.zirakusa.stone.nativeapp.data.persistence.StoneBackup
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import com.zirakusa.stone.nativeapp.data.persistence.StoneSettingsStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ajustes › Copia de seguridad: a copy goes out and comes back whole, and only Stone's own data can come in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoneBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = StoneDatabase.get(context)

    @Test fun exportThenRestoreBringsPlaylistsFavouritesCountsAndSettingsBack() {
        db.clearAll()
        val users = LibraryUserStore(context)
        val rock = users.createPlaylist("Rock", listOf("local:a", "local:b"))
        users.recordPlay("local:a"); users.recordPlay("local:a")
        db.putString("favorites", """["local:b"]""")
        StoneSettingsStore(context).setTheme("ocean")
        StoneSettingsStore(context).setConvertDestination("content://tree/dest")
        db.putString("library.playlist.cover:${rock.id}", "/data/user/0/x/cover.jpg")
        val backup = StoneBackup(context)
        val text = backup.export("1.9.0")
        // What «Guardar copia» writes is built and read back in memory first, whole.
        assertEquals(1, backup.parse(backup.exportChecked("1.9.1").decodeToString()).summary.playlists)
        assertFalse("folder grants stay out", text.contains("content://tree/dest"))
        assertFalse("private files stay out", text.contains("cover.jpg"))

        db.clearAll()
        users.createPlaylist("Otra")
        StoneSettingsStore(context).setTheme("forest")
        StoneSettingsStore(context).setConvertDestination("content://tree/new")
        val copy = backup.parse(text)
        assertEquals(1, copy.summary.playlists); assertEquals(1, copy.summary.favorites); assertEquals(1, copy.summary.plays)
        backup.restore(copy)

        assertEquals(listOf("Rock"), users.playlists().map { it.name })
        assertEquals(listOf("local:a", "local:b"), users.playlists().single().songIds)
        assertEquals(2, users.playCount("local:a"))
        assertEquals(setOf("local:b"), users.favoriteIds())
        assertEquals("ocean", StoneSettingsStore(context).read().theme)
        assertEquals("this install's folder is kept", "content://tree/new", StoneSettingsStore(context).convertDestination())
    }

    @Test fun onlyStoneCopiesAreAcceptedAndForeignKeysIgnored() {
        val backup = StoneBackup(context)
        assertThrows(StoneBackup.InvalidBackup::class.java) { backup.parse("not json") }
        assertThrows(StoneBackup.InvalidBackup::class.java) { backup.parse("""{"format":"other","version":1,"entries":{"favorites":"[]"}}""") }
        assertThrows(StoneBackup.InvalidBackup::class.java) { backup.parse("""{"format":"stone-backup","version":99,"entries":{"favorites":"[]"}}""") }
        val crafted = JSONObject().put("format", "stone-backup").put("version", 1).put("entries", JSONObject()
            .put("favorites", """["local:x"]""").put("meta.preferences-migrated", "0").put("mcp.journal", "[]")).toString()
        val copy = backup.parse(crafted)
        assertEquals(setOf("favorites"), copy.entries.keys)
        db.putString("lyrics", """{"local:keep":"la la"}""")
        backup.restore(copy)
        assertEquals("parts not in the copy are not touched", """{"local:keep":"la la"}""", db.getString("lyrics"))
        assertNull(db.getString("mcp.journal"))
        assertTrue(LibraryUserStore(context).favoriteIds().contains("local:x"))
    }

    @Test fun playlistsKeepAManualOrder() {
        val users = LibraryUserStore(context)
        val list = users.createPlaylist("Orden", listOf("local:1", "local:2", "local:3"))
        users.move(list.id, 0, 2)
        assertEquals(listOf("local:2", "local:3", "local:1"), users.playlists().first { it.id == list.id }.songIds)
        users.reorder(list.id, listOf("local:1"))
        assertEquals(listOf("local:1", "local:2", "local:3"), users.playlists().first { it.id == list.id }.songIds)
    }

    /**
     * Song ids are the phone's `content://` addresses: on the same phone they match again; a copy from another phone
     * restores without errors and the songs this phone does not have are simply not shown or counted.
     */
    @Test fun aCopyFromAnotherPhoneSkipsSongsThisPhoneDoesNotHave() {
        db.clearAll()
        val users = LibraryUserStore(context)
        val here = com.zirakusa.stone.core.Song("content://media/external/audio/media/1", "Aquí", "A", "B", "Rock", 200_000, 1, 1)
        val elsewhere = "local:content://media/external/audio/media/999999"
        users.createPlaylist("Viaje", listOf(elsewhere, here.id))
        users.recordPlay(elsewhere); users.recordPlay(here.id)
        db.putString("favorites", JSONArray(listOf(elsewhere)).toString())
        val backup = StoneBackup(context)
        val text = backup.export("1.9.0")
        db.clearAll()

        backup.restore(backup.parse(text))
        val playlist = users.playlists().single()
        assertEquals(listOf(elsewhere, here.id), playlist.songIds)
        val library = listOf(here).associateBy { it.id }
        assertEquals("what the screen shows", listOf(here), playlist.songIds.mapNotNull(library::get))
        assertEquals(mapOf(here.id to 1), users.playCounts(listOf(here)))
        assertTrue(users.favoriteIds().none { it in library })
    }
}
