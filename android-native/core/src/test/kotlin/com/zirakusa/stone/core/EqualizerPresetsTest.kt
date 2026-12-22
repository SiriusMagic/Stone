package com.zirakusa.stone.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stone's own presets keep the design rules written in [EqualizerPresets]. */
class EqualizerPresetsTest {
    private val keys = listOf("normal", "bass", "voice", "treble", "pop", "hiphop", "rock", "electronic", "metal", "rnb",
        "folk", "dance", "jazz", "classical", "latin")

    @Test fun everyPresetIsThereOnceWithTenBands() {
        assertEquals(keys, EqualizerPresets.all.map { it.key })
        EqualizerPresets.all.forEach { assertEquals(it.key, 10, it.values.size) }
        assertEquals("no two presets share a curve", EqualizerPresets.all.size, EqualizerPresets.all.map { it.values }.toSet().size)
        assertEquals(List(10) { 0 }, EqualizerPresets.values("normal"))
        assertEquals(List(10) { 0 }, EqualizerPresets.values("missing"))
    }

    @Test fun gentleAndSmooth() {
        EqualizerPresets.all.forEach { preset ->
            assertTrue("${preset.key} too loud", preset.values.all { it in -3..6 })
            assertTrue("${preset.key} jumps", preset.values.zipWithNext().all { (a, b) -> abs(a - b) <= 3 })
            assertTrue("${preset.key} pushes 31 Hz over 62 Hz", preset.values[0] <= preset.values[1])
        }
    }

    @Test fun eachPresetDoesWhatItsNameSays() {
        fun v(key: String) = EqualizerPresets.values(key)
        assertTrue(v("bass").take(3).sum() > v("bass").drop(5).sum())
        assertTrue(v("treble").takeLast(3).sum() > v("treble").take(3).sum())
        assertTrue("voice: presence over boom", v("voice").subList(5, 8).sum() > v("voice").take(3).sum())
        assertTrue("classical stays close to flat", v("classical").sumOf { abs(it) } <= 8)
    }
}
