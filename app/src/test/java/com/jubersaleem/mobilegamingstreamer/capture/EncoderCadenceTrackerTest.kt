package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EncoderCadenceTrackerTest {
    @Test fun reportsActualCounterDeltaNotRequestedFps() {
        val tracker = EncoderCadenceTracker()
        assertNull(tracker.sample(1_000, 10))
        val measured = tracker.sample(3_000, 100)!!
        assertEquals(90L, measured.encodedFrames)
        assertEquals(2_000L, measured.windowMs)
        assertEquals(45.0, measured.fps, 0.001)
    }
    @Test fun zeroOutputIsARealCounterObservationNotAHealthVerdict() {
        val tracker = EncoderCadenceTracker()
        tracker.sample(0, 4)
        assertEquals(0.0, tracker.sample(2_000, 4)!!.fps, 0.001)
    }
    @Test fun invalidTimeAndCounterResetNeverProduceFalseRate() {
        val tracker = EncoderCadenceTracker()
        tracker.sample(1_000, 50)
        assertNull(tracker.sample(999, 60))
        assertNull(tracker.sample(1_000, 60))
        assertNull(tracker.sample(1_200, 60))
        assertEquals(10.0, tracker.sample(2_000, 60)!!.fps, 0.001)
        assertNull(tracker.sample(3_000, 2))
        assertEquals(10.0, tracker.sample(4_000, 12)!!.fps, 0.001)
        assertNull(tracker.sample(20_000, 200))
        assertEquals(5.0, tracker.sample(21_000, 205)!!.fps, 0.001)
    }
}
