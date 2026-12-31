package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deep-audit regression contracts:
 * 1. A period-quantised OutputFrameClock emits exact constant-rate PTS even
 *    after stalls and rate adaptation, without retuning a healthy sibling.
 * 2. KeyframeRetryPolicy cannot leave a stream withheld indefinitely.
 * 3. OutputOrientationContract rejects rotated pixels on RTMP.
 */
class OutputClockAndKeyframeContractTest {
    @Test fun stallResyncsInOneStepRatherThanEmittingACatchUpBurst() {
        val epoch = 1_000_000_000L
        val clock = OutputFrameClock(30)
        val period = OutputFramePacing.periodNsFor(30)
        assertTrue(clock.take(epoch, true))
        assertEquals(0L, clock.presentationNs(epoch))
        assertTrue(clock.take(epoch + 10L * period, true))
        assertEquals(10L * period, clock.presentationNs(epoch))
        repeat(100) { assertFalse(clock.take(epoch + 10L * period + 1L, true)) }
    }

    @Test fun refusedSubmissionAndRateChangeNeverBurstOrCollapsePts() {
        val epoch = 1_000_000_000L
        val clock = OutputFrameClock(60)
        val period = OutputFramePacing.periodNsFor(60)
        val accepted = mutableListOf<Long>()
        for (i in 0 until 60) {
            val now = epoch + i * period
            if (i == 20) clock.setFps(45)
            if (i == 40) clock.setFps(60)
            if (!clock.take(now, true)) continue
            val before = clock.lastPts()
            val pts = clock.presentationNs(epoch)
            if (i % 3 == 2) {
                // Refused encoder submission: restore PTS floor and un-consume
                // the period, but NEVER rewind nextDueNs into an immediate burst.
                clock.rollbackPresentation(before)
                clock.restorePending()
            } else {
                accepted += pts
            }
        }
        assertTrue(accepted.size >= 20)
        val period45 = OutputFramePacing.periodNsFor(45)
        for (i in 1 until accepted.size) {
            val gap = accepted[i] - accepted[i - 1]
            assertTrue("PTS gap at $i must be one ideal period, not a collapse or burst: $gap",
                gap >= period - 1_000L && (gap == period || gap == period45))
        }
        // No sub-microsecond collapse anywhere, even across both rate changes.
        assertTrue(accepted.zipWithNext().all { (a, b) -> b - a >= period - 1_000L })
    }

    @Test fun rateAdaptationNeverPerturbsAHealthySibling() {
        val epoch = 1_000_000_000L
        val adapted = OutputFrameClock(60)
        val healthy = OutputFrameClock(60)
        val period60 = OutputFramePacing.periodNsFor(60)
        val adaptedPts = mutableListOf<Long>()
        val healthyPts = mutableListOf<Long>()
        for (i in 0 until 40) {
            val now = epoch + i * period60
            if (healthy.take(now, true)) healthyPts += healthy.presentationNs(epoch)
            if (adapted.take(now, true)) adaptedPts += adapted.presentationNs(epoch)
            if (i == 20) adapted.setFps(45)
        }
        for (i in 1 until healthyPts.size) assertEquals(period60, healthyPts[i] - healthyPts[i - 1])
        assertTrue(adaptedPts.all { it >= 0L })
        assertEquals(0L, adaptedPts.first())
    }

    @Test fun keyframeWithholdIsBoundedEvenWhenCodecIgnoresRequests() {
        val retry = KeyframeRetryPolicy()
        var now = 1_000L
        assertTrue(retry.onAwaiting(now))
        assertFalse(retry.expired(now))
        var requests = 1L
        for (step in 1..200) {
            now += 250L
            if (retry.onAwaiting(now)) requests++
            if (retry.expired(now)) break
        }
        assertTrue("withhold must expire within its bounded ceiling", retry.expired(now))
        assertTrue("bounded retry must not spin on every tick", requests <= 20L)
        retry.onKeyframeOrResume()
        assertFalse(retry.expired(now))
    }

    @Test fun orientationContractRejectsSwappedPixelsAndContainerRotation() {
        assertEquals(null, OutputOrientationContract.mismatch(1440, 2560, 1440, 2560))
        assertTrue(OutputOrientationContract.mismatch(1440, 2560, 2560, 1440) != null)
        assertTrue(OutputOrientationContract.mismatch(2560, 1440, 1440, 2560, 90) != null)
        assertTrue(OutputOrientationContract.mismatch(2560, 1440, 2560, 1440, 270) != null)
    }
}
