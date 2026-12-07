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

    @Test fun broadcastFenceValidatesMatchingMismatchedStaleAndMissingOwners() {
        val currentOwner = "owner-session-2"
        // Matching owner is accepted and advances session wall start.
        assertTrue(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = true,
            observedOwner = currentOwner,
            currentOwner = currentOwner,
            lastAcceptedOwner = currentOwner,
            incomingWallStart = 2_000L,
            currentWallStart = 1_000L,
            incomingActive = true,
            currentActive = true,
            broadcastOwnsCapture = true
        ))
        // Mismatched or prior-session owner is always rejected.
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = true,
            observedOwner = "owner-session-1",
            currentOwner = currentOwner,
            lastAcceptedOwner = currentOwner,
            incomingWallStart = 3_000L,
            currentWallStart = 2_000L,
            incomingActive = true,
            currentActive = true,
            broadcastOwnsCapture = true
        ))
        // Explicit EXTRA_STATUS_OWNER with null or blank value is rejected.
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = true,
            observedOwner = null,
            currentOwner = currentOwner,
            incomingWallStart = 3_000L
        ))
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = true,
            observedOwner = "",
            currentOwner = currentOwner,
            incomingWallStart = 3_000L
        ))
        // Stale wall-start within the same owner cannot overwrite a newer snapshot.
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = true,
            observedOwner = currentOwner,
            currentOwner = currentOwner,
            lastAcceptedOwner = currentOwner,
            incomingWallStart = 1_500L,
            currentWallStart = 2_000L,
            incomingActive = true,
            currentActive = true
        ))
        // Missing owner cannot overwrite once an owned session was observed or while BROADCAST holds capture.
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = false,
            observedOwner = null,
            currentOwner = currentOwner,
            lastAcceptedOwner = currentOwner,
            incomingWallStart = 3_000L,
            currentWallStart = 2_000L,
            incomingActive = true,
            currentActive = true,
            broadcastOwnsCapture = false
        ))
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = false,
            observedOwner = null,
            currentOwner = currentOwner,
            lastAcceptedOwner = null,
            incomingWallStart = 3_000L,
            currentWallStart = 0L,
            incomingActive = true,
            currentActive = false,
            broadcastOwnsCapture = true
        ))
        // Missing owner with non-positive or regressed wall start, or deactivating an active session, is rejected.
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = false,
            observedOwner = null,
            currentOwner = currentOwner,
            lastAcceptedOwner = null,
            incomingWallStart = 0L,
            currentWallStart = 0L,
            incomingActive = true
        ))
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = false,
            observedOwner = null,
            currentOwner = currentOwner,
            lastAcceptedOwner = null,
            incomingWallStart = 900L,
            currentWallStart = 1_000L,
            incomingActive = true,
            currentActive = true
        ))
        assertFalse(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = false,
            observedOwner = null,
            currentOwner = currentOwner,
            lastAcceptedOwner = null,
            incomingWallStart = 1_500L,
            currentWallStart = 1_000L,
            incomingActive = false,
            currentActive = true
        ))
        // Synthetic test snapshot before any owned session is accepted only with positive monotonic wall start.
        assertTrue(StatusObservationFence.acceptsBroadcast(
            hasOwnerExtra = false,
            observedOwner = null,
            currentOwner = currentOwner,
            lastAcceptedOwner = null,
            incomingWallStart = 1_000L,
            currentWallStart = 0L,
            incomingActive = true,
            currentActive = false,
            broadcastOwnsCapture = false
        ))
    }
}
