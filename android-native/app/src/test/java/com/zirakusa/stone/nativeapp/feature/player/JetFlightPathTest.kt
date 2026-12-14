package com.zirakusa.stone.nativeapp.feature.player

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The jet leaves its button, climbs over Play and lands back on the same button. */
class JetFlightPathTest {
    private val play = Offset(500f, 300f)
    private val next = Offset(700f, 300f)
    private val previous = Offset(300f, 300f)

    @Test fun nextJetGoesRoundPlayAndLandsOnNext() {
        val path = JetFlightPath.build(next, play, dome = 250f, direction = 1)
        assertEquals(next.x, path.start.x, .5f); assertEquals(next.y, path.start.y, .5f)
        assertEquals(next.x, path.end.x, .5f); assertEquals(next.y, path.end.y, .5f)
        val top = (0..100).map { path.at(it / 100f).first }.minBy { it.y }
        assertEquals(play.x, top.x, 15f)
        assertEquals(play.y - 250f, top.y, 2f)
        // First it climbs on its own side (right of Play), then crosses to the left.
        assertTrue(path.at(.1f).first.x > play.x)
        assertTrue(path.at(.6f).first.x < play.x)
    }

    @Test fun previousJetStartsOnTheLeft() {
        val path = JetFlightPath.build(previous, play, dome = 250f, direction = -1)
        assertEquals(previous.x, path.start.x, .5f)
        assertEquals(previous.x, path.end.x, .5f)
        assertTrue(path.at(.1f).first.x < play.x)
        assertTrue(path.at(.6f).first.x > play.x)
    }

    @Test fun evenSpeedAlongTheRoute() {
        val path = JetFlightPath.build(next, play, dome = 250f, direction = 1)
        val steps = (0..50).map { path.at(it / 50f).first }
        val gaps = steps.zipWithNext { a, b -> (b - a).getDistance() }
        assertTrue(gaps.max() < gaps.min() * 1.6f + 1f)
    }
}
