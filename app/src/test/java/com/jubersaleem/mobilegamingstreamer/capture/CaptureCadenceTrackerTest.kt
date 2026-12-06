package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CaptureCadenceTrackerTest {
    @Test fun acquiredProducerFramesAndCodecOutputAreDistinct() {
        val capture = CaptureCadenceTracker()
        val codec = EncoderCadenceTracker()
        assertNull(capture.sample(1_000))
        assertNull(codec.sample(1_000, 0))
        repeat(60) { capture.acquired() }
        val c = capture.sample(3_000)!!
        val e = codec.sample(3_000, 120)!!
        assertEquals(30.0, c.fps, 0.001)
        assertEquals(60.0, e.fps, 0.001)
        assertEquals(60L, c.frames)
    }
    @Test fun resizeOrReauthorizationCannotMixGenerations() {
        val tracker = CaptureCadenceTracker()
        tracker.sample(1_000)
        repeat(20) { tracker.acquired() }
        tracker.reset()
        repeat(10) { tracker.acquired() }
        assertNull(tracker.sample(2_000))
        repeat(30) { tracker.acquired() }
        assertEquals(30.0, tracker.sample(3_000)!!.fps, 0.001)
        assertNull(tracker.sample(2_999))
        assertNull(tracker.sample(30_000))
    }
}
