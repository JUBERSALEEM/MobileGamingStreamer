package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind
import com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages
import org.junit.Assert.assertEquals
import org.junit.Test

/** A live RTMP broadcast with interrupted capture must not show a bare LIVE chip. */
class FloatingCaptureInterruptionStatusTest {
    @Test
    fun interruptedCaptureShowsDegradedEvenWithLiveBroadcastMessage() {
        assertEquals(
            FloatingStatus.DEGRADED,
            floatingStatusFor(
                BroadcastStatusKind.LIVE,
                active = true,
                message = BroadcastStatusMessages.DEGRADED_PREFIX + "Screen capture ended.",
                stopRequested = false,
                capturePhase = "TEMPORARILY_UNAVAILABLE"
            )
        )
        assertEquals(
            FloatingStatus.RECONNECTING,
            floatingStatusFor(
                BroadcastStatusKind.LIVE,
                active = true,
                message = "Capture reconnecting • Waiting for video frames",
                stopRequested = false,
                capturePhase = "RECOVERING"
            )
        )
        assertEquals(
            FloatingStatus.LIVE,
            floatingStatusFor(
                BroadcastStatusKind.LIVE,
                active = true,
                message = "LIVE • 8123 kbps",
                stopRequested = false,
                capturePhase = "ACTIVE"
            )
        )
    }
}
