package com.jubersaleem.mobilegamingstreamer.diagnostics

import org.junit.Assert.*
import org.junit.Test

class CounterProgressTest {
    @Test fun distinguishesSenderStallFromMissingMeasurement() {
        val p = CounterProgress()
        assertNull(p.sample(1, 100, 1000).fps)
        assertEquals(30.0, p.sample(1, 250, 6000).fps!!, 0.0)
        val stalled = p.sample(1, 250, 11000)
        assertEquals(0.0, stalled.fps!!, 0.0)
        assertEquals(5000L, stalled.silentMs)
        assertNull(p.sample(1, null, 16000).fps)
    }
    @Test fun reconnectAndNewSessionCannotInventNegativeOrLargeRates() {
        val p = CounterProgress()
        p.sample(1, 1000, 1000)
        assertNull(p.sample(1, 0, 2000).fps)
        assertEquals(10.0, p.sample(1, 10, 3000).fps!!, 0.0)
        assertNull(p.sample(2, 5000, 4000).fps)
        assertNull(p.sample(2, 5000, 4000).fps)
    }
}
