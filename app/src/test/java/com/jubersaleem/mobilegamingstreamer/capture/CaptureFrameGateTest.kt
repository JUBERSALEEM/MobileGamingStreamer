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
    @Test fun noFirstFrameIsNotReportedAsProjectionRevocation() {
        org.junit.Assert.assertEquals("screen capture produced no first frame", FailureReason.CAPTURE_NO_FRAMES.describe())
        org.junit.Assert.assertEquals("screen capture frame could not be read", FailureReason.CAPTURE_READ_FAILED.describe())
        org.junit.Assert.assertEquals("screen capture ended", FailureReason.CAPTURE_LOST.describe())
        assertFalse(FailureReason.CAPTURE_NO_FRAMES.isRecoverable)
        assertFalse(FailureReason.CAPTURE_READ_FAILED.isRecoverable)
    }
}
