package com.zirakusa.stone.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MotorSkipsTest {
    @Test fun aSongThatClosedStoneIsSkippedOnce() {
        assertEquals("", MotorSkips.recover("", ""))
        assertEquals("content://a", MotorSkips.recover("content://a", ""))
        assertEquals(setOf("content://a", "content://b"),
            MotorSkips.decode(MotorSkips.recover("content://b", "content://a")))
        assertEquals("content://a", MotorSkips.recover("content://a", "content://a"))
        assertEquals("content://b", MotorSkips.recover("", "content://b"))
    }
}
