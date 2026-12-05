package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureCallbackGuardTest {
    private data class Resource(val value: Int)

    @Test fun captureResourceIdentityAndStopBothMatter() {
        val original = Resource(1)
        val replacement = Resource(1)
        assertEquals(original, replacement) // Equal values still are not the same Android resource.
        assertTrue(CaptureCallbackGuard.isCurrent(original, original, false))
        assertFalse(CaptureCallbackGuard.isCurrent(original, replacement, false))
        assertFalse(CaptureCallbackGuard.isCurrent(original, original, true))
        assertFalse(CaptureCallbackGuard.isCurrent(null, null, false))
    }

    @Test fun staleProjectionAndSourceCannotAffectRetainedBroadcastRecovery() {
        val oldProjection = Any(); val freshProjection = Any()
        val oldSource = Any(); val freshSource = Any()
        var state = CaptureSessionState(CapturePhase.RECOVERING)
        fun frame(source: Any, projection: Any) {
            if (CaptureCallbackGuard.isCurrent(source, freshSource, false) &&
                CaptureCallbackGuard.isCurrent(projection, freshProjection, false))
                state = CaptureSessionPolicy.onFramesResumed(state)
        }
        fun stopped(projection: Any) {
            if (CaptureCallbackGuard.isCurrent(projection, freshProjection, false))
                state = CaptureSessionPolicy.onProjectionStopped(state)
        }
        stopped(oldProjection); frame(oldSource, oldProjection); frame(oldSource, freshProjection)
        assertEquals(CapturePhase.RECOVERING, state.phase)
        frame(freshSource, freshProjection)
        assertEquals(CapturePhase.ACTIVE, state.phase)
        stopped(oldProjection)
        assertEquals(CapturePhase.ACTIVE, state.phase)
        stopped(freshProjection)
        assertEquals(CapturePhase.TEMPORARILY_UNAVAILABLE, state.phase)
    }
}
