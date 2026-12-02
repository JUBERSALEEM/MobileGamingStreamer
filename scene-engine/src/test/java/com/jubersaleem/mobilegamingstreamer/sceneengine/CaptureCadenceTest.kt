package com.jubersaleem.mobilegamingstreamer.sceneengine

import org.junit.Assert.*
import org.junit.Test

class CaptureCadenceTest {
    @Test fun captureHonoursThirtyAndSixtyAcrossPanelRates() {
        for (hz in listOf(60, 90, 120, 144)) for (fps in listOf(30, 60)) {
            val cadence = CaptureCadence(fps)
            var frames = 0
            for (i in 1..hz * 10) if (cadence.take(i * 1_000_000_000L / hz)) frames++
            assertTrue("$hz Hz -> $fps fps: $frames", frames in (fps * 10 - 2)..(fps * 10 + 2))
        }
    }

    @Test fun resizeResetAcceptsFirstFrameImmediately() {
        val cadence = CaptureCadence(30)
        assertTrue(cadence.take(1_000_000_000))
        assertFalse(cadence.take(1_000_000_001))
        cadence.reset()
        assertTrue(cadence.take(1_000_000_002))
    }

    @Test fun longPauseDoesNotCreateConversionBacklog() {
        val cadence = CaptureCadence(60)
        cadence.take(1)
        assertTrue(cadence.take(10_000_000_000))
        assertFalse(cadence.take(10_000_000_001))
    }
}
