package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Timing rules of the shared render loop. A static screen must still feed
 * the encoders, and presentation time must never go backwards.
 */
class FramePacingTest {

    private val interval = FramePacing.REPEAT_INTERVAL_NS

    @Test
    fun aPresentationIsNotDueBeforeTheIntervalHasElapsed() {
        assertFalse(FramePacing.isRepeatDue(nowNs = 1_000L + interval - 1, lastPresentNs = 1_000L))
    }

    @Test
    fun aPresentationIsDueOnceTheIntervalHasElapsed() {
        assertTrue(FramePacing.isRepeatDue(nowNs = 1_000L + interval, lastPresentNs = 1_000L))
    }

    @Test
    fun theFirstPresentationIsDueAfterOneIntervalFromTheOrigin() {
        assertFalse(FramePacing.isRepeatDue(nowNs = interval - 1, lastPresentNs = 0L))
        assertTrue(FramePacing.isRepeatDue(nowNs = interval, lastPresentNs = 0L))
    }

    @Test
    fun aStaticScreenKeepsProducingAtTheRepeatCadence() {
        // Ten seconds of a static screen, woken every 10 ms like the loop's bounded wait.
        var last = 0L
        var now = interval
        var presented = 0
        while (now <= 10 * 1_000_000_000L) {
            if (FramePacing.isRepeatDue(now, last)) {
                last = now
                presented++
            }
            now += 10_000_000L
        }
        assertTrue("expected at least 9 presentations per second, got $presented", presented >= 90)
    }

    @Test
    fun presentationTimeFollowsTheClockWhenItMovesForward() {
        assertEquals(5_000L, FramePacing.nextPresentationNs(nowNs = 5_000L, lastPtsNs = 4_000L))
    }

    @Test
    fun presentationTimeNeverGoesBackwardsOrStaysEqual() {
        val pts = FramePacing.nextPresentationNs(nowNs = 4_000L, lastPtsNs = 4_000L)
        assertTrue(pts > 4_000L)
        assertEquals(4_000L + FramePacing.MIN_STEP_NS, pts)
        val earlier = FramePacing.nextPresentationNs(nowNs = 100L, lastPtsNs = 9_000L)
        assertEquals(9_000L + FramePacing.MIN_STEP_NS, earlier)
    }

    @Test
    fun subMicrosecondClockIncreasesCannotRepeatCodecPts() {
        var last = 4_999L
        for (increment in listOf(1L, 999L, 0L)) {
            val next = FramePacing.nextPresentationNs(last + increment, last)
            assertTrue(next - last >= 1_000L)
            assertTrue(next / 1_000L > last / 1_000L)
            last = next
        }
    }

    @Test
    fun presentationClockExhaustionCannotWrapOrReuseTime() {
        try {
            FramePacing.nextPresentationNs(Long.MAX_VALUE, Long.MAX_VALUE - 999)
            throw AssertionError("expected exhaustion")
        } catch (_: IllegalArgumentException) { }
    }

    @Test
    fun aRunOfFramesIsStrictlyIncreasing() {
        var last = 0L
        var now = 1L
        repeat(1_000) {
            val next = FramePacing.nextPresentationNs(now, last)
            assertTrue("pts must increase: $next <= $last", next > last)
            last = next
            // Some frames arrive together, which is the case that used to repeat a timestamp.
            now += if (it % 7 == 0) 0L else 16_000_000L
        }
    }
}
