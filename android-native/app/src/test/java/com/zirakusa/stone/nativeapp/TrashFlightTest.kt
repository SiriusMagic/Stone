package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.feature.library.components.TrashFlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TrashFlightTest {
    private val bubbles = TrashFlight.plan(100f, 900f, 700f, 1800f, unit = 2f, random = Random(7))

    @Test fun plansTheConfiguredNumberOfBubbles() {
        assertEquals(TrashFlight.COUNT, bubbles.size)
    }

    @Test fun bubblesStartAtTheButtonAndEndAtTheBin() {
        // Al principio del vuelo cada burbuja está cerca del botón y, al llegar, justo en la papelera.
        bubbles.forEach { b ->
            val start = TrashFlight.frame(b, b.delay)
            assertNotNull(start)
            assertTrue(kotlin.math.abs(start!!.x - b.startX) < 1f)
            assertTrue(kotlin.math.abs(start.y - b.startY) < 1f)
            assertNull(TrashFlight.frame(b, 1f))
            val near = TrashFlight.frame(b, 0.999f)
            assertNotNull(near)
            assertTrue(kotlin.math.abs(near!!.x - b.endX) < 30f)
            assertTrue(kotlin.math.abs(near.y - b.endY) < 30f)
        }
    }

    @Test fun bubbleIsHiddenBeforeItsDelay() {
        val late = bubbles.maxByOrNull { it.delay }!!
        assertTrue(late.delay > 0f)
        assertNull(TrashFlight.frame(late, late.delay / 2f))
    }

    @Test fun alphaAndRadiusStayInRangeAlongTheFlight() {
        bubbles.forEach { b ->
            var p = b.delay
            while (p < 1f) {
                TrashFlight.frame(b, p)?.let { f ->
                    assertTrue("alpha ${f.alpha}", f.alpha in 0f..1f)
                    assertTrue("radius ${f.radius}", f.radius > 0f && f.radius <= b.radius)
                }
                p += 0.01f
            }
        }
    }

    @Test fun samePlanForSameSeed() {
        val again = TrashFlight.plan(100f, 900f, 700f, 1800f, unit = 2f, random = Random(7))
        assertEquals(bubbles, again)
    }
}
