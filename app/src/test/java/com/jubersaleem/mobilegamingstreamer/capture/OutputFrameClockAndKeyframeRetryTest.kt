package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/** Phase 3/4 pure policies: jitter-free ideal deadlines and bounded keyframe retries. */
class OutputFrameClockAndKeyframeRetryTest {
    @Test fun idealDeadlineIsConstantRateDespiteWakeJitter() {
        val clock = OutputFrameClock(60)
        val period = OutputFramePacing.periodNsFor(60)
        var now = 1_000_000_000L
        val deadlines = mutableListOf<Long>()
        // Inject ±2 ms wake jitter around each ideal deadline.
        for (i in 0 until 30) {
            val jitter = if (i % 3 == 0) 2_000_000L else if (i % 3 == 1) -1_500_000L else 0L
            now += period + jitter
            if (clock.take(now, true)) deadlines += clock.lastPresentedDueNs()
        }
        assertEquals(30, deadlines.size)
        for (i in 1 until deadlines.size) {
            assertEquals("ideal deadline step at $i", period, deadlines[i] - deadlines[i - 1])
        }
    }

    @Test fun constantSixtyFpsCadenceSurvivesThreeMillisecondCaptureJitter() {
        val clock = OutputFrameClock(60)
        val period = OutputFramePacing.periodNsFor(60)
        val origin = 1_000_000_000L
        val deadlines = mutableListOf<Long>()
        for (i in 0 until 600) {
            val jitter = when (i % 3) { 0 -> 3_000_000L; 1 -> -2_000_000L; else -> 0L }
            if (clock.take(origin + i * period + jitter, true)) deadlines += clock.lastPresentedDueNs()
        }
        assertEquals(600, deadlines.size)
        for (i in 1 until deadlines.size) assertEquals("constant 60 Hz step at $i", period, deadlines[i] - deadlines[i - 1])
    }

    @Test fun restorePendingRetriesRefusedHandoffBeforeStaticRepeatFloor() {
        val clock = OutputFrameClock(60)
        val period = OutputFramePacing.periodNsFor(60)
        assertTrue(clock.take(1_000_000_000L, true))
        // Simulate a refused mailbox submission on the next due tick.
        assertTrue(clock.take(1_000_000_000L + period, true))
        clock.restorePending()
        assertFalse(clock.take(1_000_000_000L + period + 1_000_000L, false))
        assertTrue(clock.take(1_000_000_000L + 2 * period, false))
    }

    @Test fun keyframeRetryBoundsRequestsAndEscalatesAfterDeadline() {
        val retry = KeyframeRetryPolicy(initialWaitMs = 500L, escalatedWaitMs = 1_000L, escalateAfterMs = 2_000L)
        assertTrue(retry.onAwaiting(0L))          // first request
        assertFalse(retry.onAwaiting(400L))       // throttled
        assertTrue(retry.onAwaiting(500L))        // initial cadence
        assertFalse(retry.onAwaiting(999L))
        assertTrue(retry.onAwaiting(1_000L))
        assertTrue(retry.onAwaiting(1_500L))
        // Still under escalation threshold: 500 ms cadence
        assertFalse(retry.onAwaiting(1_700L))
        // Once the escalation threshold is reached, the 1 s cadence starts from
        // the last 1.5 s request: the 2.0 s tick is throttled, 2.5 s fires.
        assertFalse(retry.onAwaiting(2_000L))
        assertTrue(retry.onAwaiting(2_500L))
        assertFalse(retry.onAwaiting(3_000L))
        assertTrue(retry.onAwaiting(3_500L))
        assertEquals(6L, retry.requestCount)
        assertEquals(3_500L, retry.awaitingDurationMs(3_500L))
        retry.onKeyframeOrResume()
        assertEquals(0L, retry.requestCount)
        assertEquals(0L, retry.awaitingDurationMs(3_500L))
    }
}
