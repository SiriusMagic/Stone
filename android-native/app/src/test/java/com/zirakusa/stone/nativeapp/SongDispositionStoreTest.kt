package com.zirakusa.stone.nativeapp

import android.content.Context
import com.zirakusa.stone.core.Hidden
import com.zirakusa.stone.core.Song
import com.zirakusa.stone.nativeapp.data.library.scan.SongJson
import com.zirakusa.stone.nativeapp.data.library.user.LibraryUserStore
import com.zirakusa.stone.nativeapp.data.library.user.SongDispositionStore
import com.zirakusa.stone.nativeapp.data.persistence.StoneDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SongDispositionStoreTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before fun clear() {
        context.getSharedPreferences("stone-song-disposition", 0).edit().clear().commit()
        context.getSharedPreferences("stone-library-user-data", 0).edit().clear().commit()
        StoneDatabase.get(context).clearAll()
    }

    @Test fun `playlists history and counts survive reopening`() {
        val store = LibraryUserStore(context)
        val playlist = store.createPlaylist("Viaje")
        store.add(playlist.id, "local:one")
        store.recordPlay("local:one")
        val reopened = LibraryUserStore(context)
        assertEquals(listOf("local:one"), reopened.playlists().single().songIds)
        assertEquals("local:one", reopened.recentIds().first())
        assertEquals(1, reopened.playCount("local:one"))
    }

    @Test fun `hidden and shown survive reopening`() {
        val recording = Song("content://rec", "Grabación 001", "", "", "Recordings", 1, 1, 1, recording = true)
        val song = Song("content://song", "Canción", "", "", "Music", 1, 1, 1)
        SongDispositionStore(context).apply { hide(song.id); show(recording.id, recording = true) }
        val reopened = SongDispositionStore(context)
        val split = Hidden.split(listOf(recording, song), reopened.deletedIds(), reopened.hiddenIds(), reopened.shownIds())
        assertEquals(listOf(recording), split.visible)
        assertEquals(listOf(song), split.hidden)
        reopened.hide(recording.id)
        reopened.show(song.id, recording = false)
        assertTrue(recording.id in reopened.hiddenIds())
        assertFalse(recording.id in reopened.shownIds())
        assertFalse(song.id in reopened.hiddenIds())
    }

    @Test fun `the recording mark survives the library cache`() {
        val recording = Song("content://rec", "Grabación 001", "", "", "Recordings", 1, 1, 1, recording = true)
        assertTrue(SongJson.fromJson(SongJson.toJson(recording)).recording)
        assertFalse(SongJson.fromJson(SongJson.toJson(recording.copy(recording = false))).recording)
    }
}
