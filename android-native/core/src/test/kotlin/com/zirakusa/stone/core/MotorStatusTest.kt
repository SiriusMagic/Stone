package com.zirakusa.stone.core

import com.zirakusa.stone.core.MotorStatus.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class MotorStatusTest {
    @Test fun showsWhetherItReallyWorks() {
        assertEquals(Kind.WORKING, MotorStatus.of("CONVERTING", 0, 1_000))
        assertEquals(Kind.WORKING, MotorStatus.of("COMPRESSING", 3, 1_000))
        assertEquals(Kind.STALLED, MotorStatus.of("CONVERTING", 0, MotorStatus.STALL_MS))
        assertEquals(Kind.INDEXING, MotorStatus.of("INDEXING", 0, 0))
        assertEquals(Kind.STALLED, MotorStatus.of("INDEXING", 0, MotorStatus.STALL_MS + 1))
    }

    @Test fun errorsPausesAndProblemsAreVisible() {
        assertEquals(Kind.FAILED, MotorStatus.of("FAILED", 0, 0))
        assertEquals(Kind.PAUSED, MotorStatus.of("PAUSED", 0, 0))
        assertEquals(Kind.PROBLEMS, MotorStatus.of("FINISHED", 2, 0))
        assertEquals(Kind.HIDDEN, MotorStatus.of("FINISHED", 0, 0))
        assertEquals(Kind.HIDDEN, MotorStatus.of("IDLE", 0, 0))
    }

    @Test fun percentAndLastProblems() {
        assertEquals(0, MotorStatus.percent(-1f)); assertEquals(42, MotorStatus.percent(.425f)); assertEquals(100, MotorStatus.percent(2f))
        assertEquals(listOf(2, 3), MotorStatus.keepLast(listOf(1, 2), 3, max = 2))
    }

    @Test fun anEmptyRunIsShownAndNeverRemembered() {
        assertEquals(Kind.EMPTY, MotorStatus.of("FINISHED", 0, 0, empty = true))
        assertEquals(Kind.PROBLEMS, MotorStatus.of("FINISHED", 2, 0, empty = true))
        assertEquals(Kind.HIDDEN, MotorStatus.of("FINISHED", 0, 0))
        assertEquals(false, MotorStatus.complete(0, 0, 0, 0))
        assertEquals(false, MotorStatus.complete(3, 3, 1, 2))
        assertEquals(false, MotorStatus.complete(2, 3, 0, 2))
        assertEquals(true, MotorStatus.complete(3, 3, 0, 3))
    }
}
