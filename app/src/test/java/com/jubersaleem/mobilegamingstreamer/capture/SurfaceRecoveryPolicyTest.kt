package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** M6: surface-recreation recommendation truth table (guidance only). */
class SurfaceRecoveryPolicyTest {
    @Test
    fun recommendsOnlyForQuietMidSessionEncoder() {
        assertTrue(
            SurfaceRecoveryPolicy.recommendRecreation(
                sessionActive = true,
                encoderProducedOnce = true,
                encoderQuietPastWindow = true,
                captureInterruptedOrRecovering = false
            )
        )
    }

    @Test
    fun withholdsWhileStoppedColdOrHandled() {
        // Session down: nothing to recover.
        assertFalse(
            SurfaceRecoveryPolicy.recommendRecreation(false, true, true, false)
        )
        // Never produced: startup, not a stall.
        assertFalse(
            SurfaceRecoveryPolicy.recommendRecreation(true, false, true, false)
        )
        // Fresh frames: no stall.
        assertFalse(
            SurfaceRecoveryPolicy.recommendRecreation(true, true, false, false)
        )
        // Reauth already handling it: stay out of the way.
        assertFalse(
            SurfaceRecoveryPolicy.recommendRecreation(true, true, true, true)
        )
    }

    @Test
    fun guidanceNamesManualReconnect() {
        assertTrue(SurfaceRecoveryPolicy.GUIDANCE.contains("Reconnect capture"))
    }
}
