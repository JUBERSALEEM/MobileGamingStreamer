package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The HUD must explain what is known without inventing an Android stop reason. */
class CaptureInterruptionExplanationTest {
    @Test
    fun interruptedExplanationStatesKnownBoundaryWithoutFabricatedCause() {
        val text = CaptureSessionPolicy.captureInterruptionExplanation(
            CapturePhase.TEMPORARILY_UNAVAILABLE,
            "android_projection_onStop"
        )
        assertTrue(text.contains("Android ended screen sharing"))
        assertTrue(text.contains("no reason code"))
        assertTrue(text.contains("RTMP connections, encoders and audio are retained"))
        assertTrue(text.contains("Diagnostic source: android_projection_onStop"))
        assertFalse(text.contains("thermal"))
    }

    @Test
    fun deniedAndRecoveringHaveActionableExplanations() {
        val denied = CaptureSessionPolicy.captureInterruptionExplanation(CapturePhase.REAUTHORIZATION_REQUIRED)
        assertTrue(denied.contains("permission was not granted"))
        assertTrue(denied.contains("reconnect capture"))
        val recovering = CaptureSessionPolicy.captureInterruptionExplanation(CapturePhase.RECOVERING)
        assertTrue(recovering.contains("Waiting for a fresh producer frame"))
        assertFalse(CaptureSessionPolicy.isInterrupted(CapturePhase.ACTIVE))
    }
}
