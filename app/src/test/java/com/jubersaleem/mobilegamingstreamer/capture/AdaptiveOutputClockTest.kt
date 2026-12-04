package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test
class AdaptiveOutputClockTest {
    @Test fun thermalCapChangesActualAdmissionsWithoutBurstOrTimestampReset() {
        val c = OutputFrameClock(60); assertTrue(c.take(1_000_000_000, true))
        c.setFps(15)
        assertFalse(c.take(1_016_666_667, true))
        assertTrue(c.take(1_066_666_667, true))
        c.setFps(60)
        assertFalse(c.take(1_066_666_668, true))
        assertTrue(c.take(1_083_333_334, true))
    }
}
