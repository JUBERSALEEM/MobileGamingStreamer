package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class OutputProgressWatchdogTest {
    @Test fun silentSocketExpiresAtBound() {
        val watch = OutputProgressWatchdog()
        assertFalse(watch.stalled(1, 100, 1_000))
        assertFalse(watch.stalled(1, 100, 30_999))
        assertTrue(watch.stalled(1, 100, 31_000))
    }

    @Test fun newTransportAndCounterResetNeverInheritOldDeadline() {
        val watch = OutputProgressWatchdog()
        assertFalse(watch.stalled(1, 1_000, 1_000))
        assertFalse(watch.stalled(2, 0, 100_000))
        assertFalse(watch.stalled(2, 20, 125_000))
        assertFalse(watch.stalled(2, 0, 150_000))
        assertFalse(watch.stalled(2, 0, 179_999))
        assertTrue(watch.stalled(2, 0, 180_000))
    }

    @Test fun simulatedTwelveHoursOfProgressDoesNotTriggerRecovery() {
        val watch = OutputProgressWatchdog()
        repeat(12 * 60 * 12) { tick ->
            assertFalse(watch.stalled(1, tick * 1000L, tick * 5_000L))
        }
    }

    @Test fun oneSilentSiblingDoesNotAffectHealthyWatchdog() {
        val healthy = OutputProgressWatchdog()
        val failed = OutputProgressWatchdog()
        repeat(100) { tick ->
            assertFalse(healthy.stalled(1, tick * 1000L, tick * 5_000L))
            assertEquals(tick >= 6, failed.stalled(1, 0, tick * 5_000L))
        }
    }
}
