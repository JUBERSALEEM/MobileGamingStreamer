package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureMediaDeadlineTest {
    @Test fun missingSharedCaptureCannotSpendAConnectedDestinationsMediaDeadline() {
        assertEquals(1_000L, CaptureMediaDeadline.deferMs(PipelineState.CONNECTED, true, false, 0, 30_000, 10_000))
        assertEquals(1_000L, CaptureMediaDeadline.deferMs(PipelineState.CONNECTED, false, false, 0, 30_000, 10_000))
        assertEquals(9_000L, CaptureMediaDeadline.deferMs(PipelineState.CONNECTED, false, true, 40_000, 41_000, 10_000))
        assertEquals(0L, CaptureMediaDeadline.deferMs(PipelineState.CONNECTED, false, true, 40_000, 50_000, 10_000))
    }
    @Test fun stalledConnectAndReconnectDoNotGetCaptureExemptions() {
        for (state in listOf(PipelineState.STARTING, PipelineState.RECONNECTING, PipelineState.FAILED, PipelineState.LIVE))
            assertEquals(0L, CaptureMediaDeadline.deferMs(state, true, false, 0, 99_000, 10_000))
    }
}
