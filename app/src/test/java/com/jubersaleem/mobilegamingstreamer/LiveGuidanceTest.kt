package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveGuidanceTest {
    @Test fun interruptedCaptureCannotAppearHealthy() {
        val result = liveGuidance("REAUTHORIZATION_REQUIRED", "HEALTHY", true, true, false, "", false)
        assertEquals("Needs attention", result.headline)
        assertTrue(result.detail.contains("Screen capture interrupted"))
        assertTrue(result.detail.contains("Audio delivery not verified"))
    }
    @Test fun reconnectingTakesPriorityOverPreviewAndOldHealth() {
        val result = liveGuidance("RECOVERING", "HEALTHY", true, true, true, "", true)
        assertEquals("Recovering", result.headline)
        assertTrue(result.detail.contains("Stream audio muted"))
    }
    @Test fun noEncoderProgressNeverClaimsLocalPipelineResponding() {
        assertEquals("Checking the stream", liveGuidance("ACTIVE", "HEALTHY", false, true, false, "", false).headline)
        assertEquals("Local pipeline responding", liveGuidance("ACTIVE", "HEALTHY", true, true, false, "", false).headline)
    }
}
