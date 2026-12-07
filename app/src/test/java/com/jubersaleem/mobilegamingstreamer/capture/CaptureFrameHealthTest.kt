package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test
class CaptureFrameHealthTest {
    @Test fun callbacksWithSameTimestampNeverProveFreshness() {
        val h = CaptureFrameHealth(0)
        assertTrue(h.acquired(10, 0, true))
        for (now in 100L..10_100L step 500) assertFalse(h.acquired(10, now, true))
        assertEquals(CaptureFrameHealth.State.STALLED, h.tick(10_100))
        assertFalse(h.acquired(11, 10_101, true))
    }
    @Test fun staticProducerSilenceIsQuietNotFalselyConfirmedStall() {
        val h = CaptureFrameHealth(0); h.acquired(10, 0, true)
        assertEquals(CaptureFrameHealth.State.QUIET, h.tick(120_000))
        assertTrue(h.acquired(11, 120_001, true))
        assertEquals(CaptureFrameHealth.State.RUNNING, h.state)
    }
    @Test fun oldBufferAndRepeatedTimestampCannotSatisfyResize() {
        val h = CaptureFrameHealth(0); h.acquired(10, 0, true); h.resizing()
        assertFalse(h.acquired(11, 10, false)); assertFalse(h.acquired(10, 11, true))
        assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, h.state)
        assertTrue(h.acquired(12, 12, true))
    }
    @Test fun regressingOrInvalidProducerTimestampsDoNotProveNewCapture() {
        val h = CaptureFrameHealth(100)
        assertFalse(h.acquired(-1, 100, true))
        assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, h.state)
        assertTrue(h.acquired(1000, 101, true))
        assertFalse(h.acquired(900, 102, true))
        assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, h.state)
        assertFalse(h.acquired(950, 103, true))
        assertTrue(h.acquired(1001, 104, true))
        assertFalse(h.acquired(1002, 99, true))
        assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, h.state)
        assertTrue(h.acquired(1002, 105, true))
    }
    @Test fun sparseDuplicateCallbacksAndInvalidClocksAreNotAContinuousStall() {
        val h = CaptureFrameHealth(0)
        assertFalse(h.acquired(0, 0, true))
        assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, h.state)
        assertTrue(h.acquired(1000, 1, true))
        assertFalse(h.acquired(1000, 100, true))
        assertFalse(h.acquired(1000, 10_100, true))
        assertEquals(CaptureFrameHealth.State.QUIET, h.tick(10_100))
        assertFalse(h.acquired(-1, 10_200, true))
        assertFalse(h.acquired(-1, 20_300, true))
        assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, h.tick(20_300))
    }
    @Test fun continuousRepeatedRegressedTimestampStallsButAdvancingResetClockIsUnknown() {
        val h = CaptureFrameHealth(0); assertTrue(h.acquired(10_000, 0, true))
        for (now in 100L..10_100L step 500) assertFalse(h.acquired(9_000, now, true))
        assertEquals(CaptureFrameHealth.State.STALLED, h.tick(10_100))
        val resetting = CaptureFrameHealth(0); assertTrue(resetting.acquired(1_000_000, 0, true))
        for (now in 100L..20_100L step 500) {
            assertFalse(resetting.acquired(now, now, true))
            assertEquals(CaptureFrameHealth.State.WAITING_FOR_FRESH_FRAME, resetting.tick(now))
        }
        assertTrue(resetting.acquired(1_000_001, 20_101, true))
    }
    @Test fun stoppingAndStoppedCannotBeResurrectedByLateCallbacks() {
        val h = CaptureFrameHealth(0); h.stopping(); h.resizing()
        assertFalse(h.acquired(1, 1, true)); assertEquals(CaptureFrameHealth.State.STOPPING, h.tick(10_000))
        h.stopped(); h.resizing(); assertFalse(h.acquired(2, 2, true))
        assertEquals(CaptureFrameHealth.State.STOPPED, h.state)
    }
    @Test fun sporadicDuplicateFollowedBySilenceIsNotConfirmedContinuousFailure() {
        val h = CaptureFrameHealth(0); h.acquired(1, 0, true); h.acquired(1, 10, true)
        assertEquals(CaptureFrameHealth.State.QUIET, h.tick(20_000))
    }
}
