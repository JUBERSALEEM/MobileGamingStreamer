package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure pacing/backpressure contracts, not proof of platform EGL/codec isolation. */
class OutputClockIsolationTest {
    @Test fun earlyArrivalSurvivesUntilDeadlineWithoutAnotherCaptureNotification() {
        val clock = OutputFrameClock(60)
        assertTrue(clock.take(1_000_000_000L, true))
        // A 3.7 ms early 60 Hz notification is inside the ~5.56 ms jitter slack:
        // it is accepted on its exact ideal deadline instead of skipping a frame
        // and creating a 33 ms PTS gap. 0.5.70 discarded this notification; the
        // next poll incorrectly treated it as static content and waited 100 ms.
        assertTrue(clock.take(1_013_000_000L, true))
        assertEquals(1_000_000_000L + OutputFramePacing.periodNsFor(60), clock.lastPresentedDueNs())
        org.junit.Assert.assertFalse(clock.take(1_017_000_000L, false))
    }
    @Test fun jitteredSixtyFpsNotificationsDoNotBecomeThirtyFpsOnIdlePolls() {
        val clock = OutputFrameClock(60)
        var presented = 0
        val origin = 1_000_000_000L
        for (frame in 0 until 600) {
            val deadline = origin + frame * 1_000_000_000L / 60
            if (clock.take(deadline - if(frame % 2 == 0) 0L else 1_800_000L, true)) presented++
            if (clock.take(deadline, false)) presented++
        }
        assertEquals(600, presented)
    }
    @Test fun renderWakeHonoursNearDeadlineRatherThanFixedEightMillisecondSleep() {
        val clock = OutputFrameClock(60)
        clock.take(1_000_000_000L, true)
        assertEquals(2L, clock.nextWakeDelayMs(1_015_000_000L))
        assertEquals(1L, clock.nextWakeDelayMs(1_016_500_000L))
        assertEquals(1L, clock.nextWakeDelayMs(2_000_000_000L))
    }

    @Test fun idleWaitsForRepeatButRetainedFrameAndAnimationWakeAtTheirDeadline() {
        val clock = OutputFrameClock(60)
        clock.take(1_000_000_000L, true)
        assertEquals(100L, clock.nextWakeDelayMs(1_000_000_000L, false))
        assertEquals(17L, clock.nextWakeDelayMs(1_000_000_000L, true))
        org.junit.Assert.assertFalse(clock.take(1_010_000_000L, true))
        assertEquals(7L, clock.nextWakeDelayMs(1_010_000_000L, false))
        assertTrue(clock.take(1_016_666_667L, false))
        assertEquals(100L, clock.nextWakeDelayMs(1_016_666_667L, false))
    }

    @Test fun staticMinuteHasBoundedWakeCountNotEightMillisecondPolling() {
        val clock = OutputFrameClock(60)
        var now = 1_000_000_000L
        clock.take(now, true)
        var wakes = 0
        val end = now + 60_000_000_000L
        while (now < end) {
            now += clock.nextWakeDelayMs(now, false) * 1_000_000L
            clock.take(now, false)
            wakes++
        }
        assertEquals(600, wakes)
    }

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
