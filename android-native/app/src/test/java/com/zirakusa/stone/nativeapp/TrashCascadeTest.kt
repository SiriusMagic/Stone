package com.zirakusa.stone.nativeapp

import androidx.compose.ui.geometry.Offset
import com.zirakusa.stone.nativeapp.feature.library.components.TrashCascadeRules as R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashCascadeTest {
    @Test fun easeStartsAtZeroEndsAtOneAndIsClamped() {
        assertEquals(0f, R.ease(0f), 1e-6f)
        assertEquals(.5f, R.ease(.5f), 1e-6f)
        assertEquals(1f, R.ease(1f), 1e-6f)
        assertEquals(0f, R.ease(-3f), 1e-6f)
        assertEquals(1f, R.ease(7f), 1e-6f)
    }

    @Test fun bezierHitsItsStartAndEndPoints() {
        val a = Offset(10f, 20f)
        val b = Offset(300f, 400f)
        val c = R.quadBezier(a, Offset(50f, 500f), b, 0f)
        val d = R.quadBezier(a, Offset(50f, 500f), b, 1f)
        assertEquals(a.x, c.x, 1e-4f); assertEquals(a.y, c.y, 1e-4f)
        assertEquals(b.x, d.x, 1e-4f); assertEquals(b.y, d.y, 1e-4f)
    }

    @Test fun lettersLeaveInOrderAndCoverLast() {
        assertTrue(R.letterDelay(1) > R.letterDelay(0))
        assertTrue(R.coverDelay(15) > R.letterDelay(14))
        assertTrue(R.totalMs(15) > R.coverDelay(15))
    }

    @Test fun pieceIsNotInFlightBeforeItsDelay() {
        assertTrue(R.flightT(100f, 500f) < 0f)
        assertEquals(0f, R.flightT(500f, 500f), 1e-6f)
        assertEquals(1f, R.flightT(500f + R.FLIGHT_MS, 500f), 1e-6f)
    }
}
