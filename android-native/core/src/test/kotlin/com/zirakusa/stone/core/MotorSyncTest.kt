package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotorSyncTest {
    private fun song(uri: String, size: Long = 10, video: Boolean = false) =
        Song(uri, "t", "a", "al", "f", 1000, size, 5, isVideo = video)

    @Test fun signatureIgnoresOrderAndVideos() {
        val a = MotorSync.signature(listOf(song("1"), song("2"), song("v", video = true)))
        assertEquals(a, MotorSync.signature(listOf(song("2"), song("1"))))
        assertNotEquals(a, MotorSync.signature(listOf(song("1"), song("2", size = 11))))
        assertNotEquals(a, MotorSync.signature(listOf(song("1"))))
        assertEquals("", MotorSync.signature(listOf(song("v", video = true))))
    }

    @Test fun convertsOnlyWhenSomethingChanged() {
        val songs = listOf(song("1"))
        assertTrue(MotorSync.shouldConvert("content://x", songs, ""))
        assertFalse(MotorSync.shouldConvert("content://x", songs, MotorSync.signature(songs)))
        assertFalse(MotorSync.shouldConvert("", songs, ""))
        assertFalse(MotorSync.shouldConvert("content://x", emptyList(), ""))
    }
}
