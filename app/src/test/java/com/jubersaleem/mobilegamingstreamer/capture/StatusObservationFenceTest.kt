package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusObservationFenceTest {
    @Test fun missingOldSessionAndOldProcessSnapshotsAreNotCurrent() {
        assertTrue(StatusObservationFence.current("processA:2", "processA:2"))
        assertFalse(StatusObservationFence.current(null, "processA:2"))
        assertFalse(StatusObservationFence.current("", ""))
        assertFalse(StatusObservationFence.current("processA:1", "processA:2"))
        assertFalse(StatusObservationFence.current("processB:2", "processA:2"))
    }
}
