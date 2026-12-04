package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class CaptureResizeReadinessTest {
    @Test fun pendingOldNotificationCanDrainButCannotSatisfyResizeFreshness() {
        val gate = CaptureResizeReadiness()
        gate.resizing(19)
        assertFalse(gate.isPostResizeArrival(19))
        assertTrue(gate.isPostResizeArrival(20))
    }
    @Test fun repeatedResizeRejectsNotificationsFromSupersededBoundary() {
        val gate = CaptureResizeReadiness()
        gate.resizing(19)
        gate.resizing(21)
        assertFalse(gate.isPostResizeArrival(20))
        assertFalse(gate.isPostResizeArrival(21))
        assertTrue(gate.isPostResizeArrival(22))
    }
    @Test fun initialFrameAndLongRepeatedResizeSequencesDoNotManufactureFreshness() {
        val gate = CaptureResizeReadiness()
        assertFalse(gate.isPostResizeArrival(0))
        assertTrue(gate.isPostResizeArrival(1))
        for (arrival in 1L..10000L) {
            gate.resizing(arrival)
            assertFalse(gate.isPostResizeArrival(arrival))
            assertTrue(gate.isPostResizeArrival(arrival + 1))
        }
    }
}
