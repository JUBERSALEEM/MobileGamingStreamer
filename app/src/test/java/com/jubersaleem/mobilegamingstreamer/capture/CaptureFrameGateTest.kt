package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureFrameGateTest {
    @Test fun boundedFirstFrameWait() {
        assertFalse(CaptureFrameGate.timedOut(0))
        assertFalse(CaptureFrameGate.timedOut(9_999))
        assertTrue(CaptureFrameGate.timedOut(10_000))
        assertTrue(CaptureFrameGate.timedOut(60_000))
    }
}
