package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class FpsStatusSnapshotTest {
    @Test fun olderSnapshotsAndNewSessionsCannotResurrectOldRates() {
        val state = FpsStatusSnapshot()
        state.observe("one", 60, 1_000)
        state.observe("one", 30, 2_000)
        state.observe("one", 60, 1_000)
        assertEquals(30, state.value(2_001, "one"))
        assertEquals(0, state.value(7_001, "one"))
        assertEquals(0, state.value(2_001, "two"))
        state.observe("two", 0, 0)
        assertEquals(0, state.value(2_001, "two"))
        state.observe("two", 45, 2_002)
        assertEquals(45, state.value(2_002, "two"))
        state.clear()
        assertEquals(0, state.value(2_002, "two"))
    }
}
