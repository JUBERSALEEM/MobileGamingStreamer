package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure pacing/backpressure contracts, not proof of platform EGL/codec isolation. */
class OutputClockIsolationTest {
    @Test fun oneTwoAndThreeClocksRetainIndependentRates() {
        for (count in 1..3) {
            val rates = listOf(60, 30, 15).take(count)
            val clocks = rates.map { OutputFrameClock(it) }
            val counts = IntArray(count)
            repeat(1440) { tick ->
                val now = 1_000_000_000L + tick * 1_000_000_000L / 144
                clocks.forEachIndexed { index, clock -> if (clock.take(now, true)) counts[index]++ }
            }
            rates.forEachIndexed { index, fps ->
                assertTrue("$count clocks slot $index: ${counts[index]}", counts[index] in fps * 10 - 1..fps * 10 + 1)
            }
        }
    }

    @Test fun longStallSkipsOldDeadlinesRatherThanBurstReplaying() {
        val clock = OutputFrameClock(60)
        assertTrue(clock.take(1_000_000_000L, true))
        assertTrue(clock.take(11_000_000_000L, true))
        var repeated = 0
        repeat(100) { if (clock.take(11_000_000_001L, true)) repeated++ }
        assertEquals(0, repeated)
    }

    @Test fun oneSaturatedBacklogDoesNotMutateSiblings() {
        val policies = List(3) { VideoBacklogPolicy.forOutput(30) }
        repeat(300) {
            policies[0].onVideoFrame(VideoBacklogPolicy.highWaterFor(30) + 1, false)
            for (index in 1..2) assertEquals(VideoBacklogPolicy.Action.SEND,
                policies[index].onVideoFrame(0, false))
        }
        assertTrue(policies[0].dropping)
    }
}
