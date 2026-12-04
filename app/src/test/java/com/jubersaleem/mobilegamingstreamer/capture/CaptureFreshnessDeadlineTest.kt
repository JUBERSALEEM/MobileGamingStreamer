package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class CaptureFreshnessDeadlineTest {
    @Test fun initialResizeCannotRenewStartupDeadline() {
        val d = CaptureFreshnessDeadline(100)
        d.resized(9_000)
        assertFalse(d.timedOut(10_099))
        assertTrue(d.timedOut(10_100))
        assertEquals(1L, d.generation)
    }
    @Test fun repeatedResizeWithoutAcquisitionCannotHideCaptureStall() {
        val d = CaptureFreshnessDeadline(0)
        d.acquired()
        d.resized(100)
        for (now in 1_000L..10_000L step 1_000) d.resized(now)
        assertEquals(100L, d.waitingSinceMs)
        assertTrue(d.timedOut(10_100))
        assertEquals(11L, d.generation)
    }
    @Test fun realAcquisitionAllowsNextResizeItsOwnUnchangedDeadline() {
        val d = CaptureFreshnessDeadline(0)
        d.acquired()
        assertFalse(d.timedOut(100_000))
        d.resized(100_000)
        assertFalse(d.timedOut(109_999))
        assertTrue(d.timedOut(110_000))
        d.acquired()
        assertFalse(d.timedOut(110_000))
        d.resized(120_000)
        assertEquals(120_000L, d.waitingSinceMs)
    }
}
