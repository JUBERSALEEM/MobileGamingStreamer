package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentEncoderFpsTest {
    @Test fun onlyCurrentFreshOrderedCallbacksAreVisible() {
        val fps = RecentEncoderFps()
        fps.begin(1)
        fps.record(1, 60, 1_000, 1_000)
        assertEquals(60, fps.value(1, 6_000))
        assertEquals(0, fps.value(1, 6_001))
        fps.record(1, 30, 2_000, 8_000) // queued for too long
        assertEquals(0, fps.value(1, 8_000))
        fps.record(1, 30, 8_000, 8_000)
        fps.record(1, 60, 7_999, 8_001) // out of order
        assertEquals(30, fps.value(1, 8_001))
        fps.begin(2)
        fps.record(1, 60, 8_002, 8_002)
        assertEquals(0, fps.value(2, 8_002))
        fps.record(2, 45, 8_003, 8_003)
        assertEquals(45, fps.value(2, 8_003))
        assertEquals(0, fps.value(2, 8_002)) // clock regression
        assertEquals(0, fps.value(1, 8_003))
    }
    @Test fun invalidSamplesNeverBecomeEvidence() {
        val fps = RecentEncoderFps()
        fps.begin(9)
        fps.record(9, 0, 1_000, 1_000)
        fps.record(9, 30, 1_001, 1_000)
        assertEquals(0, fps.value(9, 1_000))
    }
}
