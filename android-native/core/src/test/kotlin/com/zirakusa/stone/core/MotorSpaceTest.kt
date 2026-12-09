package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MotorSpaceTest {
    @Test fun estimatesByQuality() {
        val threeMinutes = 180_000L
        assertEquals(20_160_000L, MotorSpace.estimate(threeMinutes, 0))
        assertEquals(12_600_000L, MotorSpace.estimate(threeMinutes, 1))
        assertEquals(6_120_000L, MotorSpace.estimate(threeMinutes, 2))
        assertEquals(20_160_000L, MotorSpace.estimate(threeMinutes, 9))
        assertEquals(0L, MotorSpace.estimate(-5, 0))
    }

    @Test fun labelsInSpanish() {
        assertEquals("2,4 GB", MotorSpace.label(2_400_000_000))
        assertEquals("850 MB", MotorSpace.label(850_400_000))
        assertEquals("1 KB", MotorSpace.label(12))
        assertEquals("0 KB", MotorSpace.label(0))
    }
}
