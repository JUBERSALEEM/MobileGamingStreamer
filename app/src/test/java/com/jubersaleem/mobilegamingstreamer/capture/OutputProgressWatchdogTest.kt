package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/** Video-specific watchdog tests: DeliveryStats.lastVideoMs + generation only. */
class OutputProgressWatchdogTest {
    @Test fun silentVideoWriteExpiresAtBoundEvenWhenAudioAdvances() {
        val watch = OutputProgressWatchdog(stallMs = 30_000L)
        assertFalse(watch.stalled(1L, 100L, 100L, 1_000L).videoStalled)
        assertFalse(watch.stalled(1L, 100L, 101L, 30_999L).videoStalled)
        assertTrue(watch.stalled(1L, 100L, 102L, 31_000L).videoStalled)
        assertEquals(VideoStallDetector.Kind.VIDEO_ONLY_STALL,
            watch.stalled(1L, 100L, 102L, 31_000L).kind)
    }

    @Test fun newTransportAndMissingFirstVideoNeverInheritOldDeadline() {
        val watch = OutputProgressWatchdog(stallMs = 30_000L)
        assertFalse(watch.stalled(1L, 1_000L, 1_000L, 1_000L).videoStalled)
        assertEquals(VideoStallDetector.Kind.UNKNOWN,
            watch.stalled(2L, null, null, 100_000L).kind)
        assertFalse(watch.stalled(2L, 20L, null, 125_000L).videoStalled)
        assertFalse(watch.stalled(2L, 20L, null, 150_000L).videoStalled)
        assertFalse(watch.stalled(2L, 20L, null, 154_999L).videoStalled)
        assertTrue(watch.stalled(2L, 20L, null, 155_000L).videoStalled)
    }

    @Test fun simulatedTwelveHoursOfVideoProgressDoesNotTriggerRecovery() {
        val watch = OutputProgressWatchdog()
        repeat(12 * 60 * 12) { tick ->
            assertFalse(watch.stalled(1L, tick * 1000L, tick * 1000L, tick * 5_000L).videoStalled)
        }
    }

    @Test fun oneSilentSiblingDoesNotAffectHealthyWatchdog() {
        val healthy = OutputProgressWatchdog()
        val failed = OutputProgressWatchdog()
        repeat(100) { tick ->
            assertFalse(healthy.stalled(1L, tick * 1000L, tick * 1000L, tick * 5_000L).videoStalled)
            assertEquals(tick >= 4, failed.stalled(1L, 0L, 0L, tick * 5_000L).videoStalled)
        }
    }

    @Test fun resetDiscardsPreviousGenerationBaseline() {
        val watch = OutputProgressWatchdog(stallMs = 20_000L)
        assertFalse(watch.stalled(1L, 100L, 100L, 0L).videoStalled)
        assertTrue(watch.stalled(1L, 100L, 100L, 20_000L).videoStalled)
        watch.reset()
        assertFalse(watch.stalled(1L, null, null, 500_000L).videoStalled)
    }
}
