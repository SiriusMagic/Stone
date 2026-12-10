package com.zirakusa.stone.nativeapp

import com.zirakusa.stone.nativeapp.playback.control.AudioMode
import com.zirakusa.stone.nativeapp.playback.motor.PollPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PollPolicyTest {
    @Test fun cineKeepsTheInterfaceSmooth() {
        assertEquals(150L, PollPolicy.intervalMs(AudioMode.HIFI, playing = true))
    }

    @Test fun eachLowerModeAsksTheEngineLessOften() {
        val cine = PollPolicy.intervalMs(AudioMode.HIFI, true)
        val balanced = PollPolicy.intervalMs(AudioMode.BALANCED, true)
        val eco = PollPolicy.intervalMs(AudioMode.BATTERY, true)
        val sleepy = PollPolicy.intervalMs(AudioMode.SLEEPY, true)
        assertTrue(cine < balanced)
        assertTrue(balanced < eco)
        assertTrue(eco < sleepy)
    }

    @Test fun customBehavesLikeBalanced() {
        assertEquals(PollPolicy.intervalMs(AudioMode.BALANCED, true),
            PollPolicy.intervalMs(AudioMode.CUSTOM, true))
    }

    @Test fun sportsPollsLikeBalanced() {
        assertEquals(PollPolicy.intervalMs(AudioMode.BALANCED, true),
            PollPolicy.intervalMs(AudioMode.SPORTS, true))
    }

    @Test fun pausedIsTheSlowestRegardlessOfMode() {
        AudioMode.entries.forEach { mode ->
            assertEquals(PollPolicy.PAUSED_MS, PollPolicy.intervalMs(mode, playing = false))
        }
    }

    @Test fun everyIntervalIsPositive() {
        AudioMode.entries.forEach { mode ->
            assertTrue(PollPolicy.intervalMs(mode, true) > 0)
            assertTrue(PollPolicy.intervalMs(mode, false) > 0)
        }
    }
}
