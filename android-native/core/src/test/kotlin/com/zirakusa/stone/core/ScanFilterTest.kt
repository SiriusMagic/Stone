package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanFilterTest {
    private fun song(n: String, ms: Long, bytes: Long, video: Boolean = false) =
        Song("content://x/$n", n, "", "", "", ms, bytes, 1, isVideo = video)

    @Test fun hidesShortOrSmallSongsOnly() {
        val filter = ScanFilter(minDurationMs = 30_000, minBytes = 100_000)
        assertTrue(filter.tooSmall(song("tone", 5_000, 900_000)))
        assertTrue(filter.tooSmall(song("tiny", 200_000, 50_000)))
        assertFalse(filter.tooSmall(song("song", 200_000, 4_000_000)))
        // Duration hides at or below the limit; size only below it.
        assertTrue("exactly the duration limit hides", filter.tooSmall(song("edge", 30_000, 900_000)))
        assertFalse("one millisecond longer stays", filter.tooSmall(song("longer", 30_001, 900_000)))
        assertFalse("exactly the size limit stays", filter.tooSmall(song("size", 200_000, 100_000)))
        assertFalse("unknown duration or size never hides", filter.tooSmall(song("unknown", 0, 0)))
        assertFalse("videos are never filtered", filter.tooSmall(song("clip", 5_000, 10, video = true)))
        assertFalse(ScanFilter.OFF.tooSmall(song("tone", 5_000, 10)))
        assertFalse(ScanFilter.OFF.active)
    }

    @Test fun shownAgainStaysVisible() {
        val tone = song("tone", 3_000, 20_000); val music = song("music", 200_000, 4_000_000)
        val filter = ScanFilter(minDurationMs = 15_000)
        assertEquals(listOf(tone), Hidden.split(listOf(tone, music), emptySet(), emptySet(), emptySet(), filter).hidden)
        assertEquals(listOf(tone, music), Hidden.split(listOf(tone, music), emptySet(), emptySet(), setOf(tone.id), filter).visible)
        assertTrue(Hidden.automatic(tone, filter))
        assertFalse(Hidden.automatic(music, filter))
    }
}
