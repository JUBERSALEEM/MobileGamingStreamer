package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureResizeRecoveryTest {
    @Test fun oneRebindDoesNotProveFreshFrameOrRenewTheDeadline() {
        val recovery = CaptureResizeRecovery()
        val deadline = CaptureFreshnessDeadline(0)
        deadline.acquired(); deadline.resized(100); recovery.resized()
        var calls = 0
        assertEquals(CaptureResizeRecovery.Outcome.NOT_DUE, recovery.attempt(2_099, deadline.waitingSinceMs) { calls++; true })
        assertEquals(CaptureResizeRecovery.Outcome.REBOUND_UNVERIFIED, recovery.attempt(2_100, deadline.waitingSinceMs) { calls++; true })
        assertTrue(deadline.awaitingFrame)
        for (t in 3_000L..10_000L step 1_000) {
            deadline.resized(t); recovery.resized()
            assertEquals(CaptureResizeRecovery.Outcome.NOT_DUE, recovery.attempt(t, deadline.waitingSinceMs) { calls++; true })
        }
        assertEquals(1, calls)
        assertTrue(deadline.timedOut(10_100))
        deadline.acquired(); recovery.acquired()
        deadline.resized(20_000); recovery.resized()
        assertEquals(CaptureResizeRecovery.Outcome.REBOUND_UNVERIFIED, recovery.attempt(22_000, deadline.waitingSinceMs) { calls++; true })
        assertEquals(2, calls)
    }
    @Test fun failedOrThrowingRebindIsBoundedAndNeverFabricatesHealth() {
        val recovery = CaptureResizeRecovery()
        recovery.resized()
        assertEquals(CaptureResizeRecovery.Outcome.FAILED, recovery.attempt(2_000, 0) { throw IllegalStateException() })
        assertEquals(CaptureResizeRecovery.Outcome.NOT_DUE, recovery.attempt(9_000, 0) { true })
        recovery.acquired(); recovery.resized()
        assertEquals(CaptureResizeRecovery.Outcome.FAILED, recovery.attempt(12_000, 10_000) { false })
        assertFalse(CaptureResizeReadiness().isPostResizeArrival(0))
    }
    @Test fun unchangedResizeDoesNotInvalidateAHealthyAcquisition() {
        val sizes = CaptureSizeMailbox()
        val health = CaptureFrameHealth(0)
        assertTrue(health.acquired(100, 100, true))
        sizes.offer(1920, 1080, CaptureSizeMailbox.Requester.PROJECTION_CONTENT)
        val size = sizes.take()!!
        // Exercise the same decision shared by both production owners.
        if (size.differsFrom(1920, 1080)) health.resizing()
        assertTrue(size.differsFrom(1080, 1920))
        assertEquals(CaptureFrameHealth.State.RUNNING, health.state)
    }
}
