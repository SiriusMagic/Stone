package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupRulesTest {
    @Test fun personalDataGoesInTheCopy() {
        assertEquals(BackupRules.Part.SETTINGS, BackupRules.part("setting.theme"))
        assertEquals(BackupRules.Part.PLAYLISTS, BackupRules.part("library.playlists"))
        assertEquals(BackupRules.Part.FAVORITES, BackupRules.part("favorites"))
        assertEquals(BackupRules.Part.STATS, BackupRules.part("library.count:local:content://x/1"))
        assertEquals(BackupRules.Part.STATS, BackupRules.part("library.recent"))
        assertEquals(BackupRules.Part.LYRICS, BackupRules.part("lyrics"))
        assertEquals(BackupRules.Part.HIDDEN, BackupRules.part("disposition.hidden"))
        assertEquals(BackupRules.Part.EQUALIZER, BackupRules.part("tool.equalizerValues"))
        assertTrue(BackupRules.include("setting.theme", "dark"))
    }

    @Test fun installSpecificThingsStayOut() {
        assertNull(BackupRules.part("setting.convertDestination"))
        assertNull(BackupRules.part("disposition.deleted"))
        assertNull(BackupRules.part("playback.queue"))
        assertNull(BackupRules.part("library.playlist.cover:custom-1"))
        assertNull(BackupRules.part("lyrics-index"))
        assertFalse("a private image path", BackupRules.include("setting.look.background", "/data/user/0/x/files/bg.jpg"))
        assertFalse("a folder grant", BackupRules.include("setting.look.font", "content://com.android/tree/1"))
    }
}
