package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuckCleanupRecoveryPolicyTest {
    @Test
    fun hangsOnlyRestartAfterGraceWithCaptureStillHeldAndNoSession() {
        val grace = StuckCleanupRecoveryPolicy.CLEANUP_GRACE_MS
        assertFalse(StuckCleanupRecoveryPolicy.shouldRestartProcess(grace - 1L, true, false))
        assertFalse(StuckCleanupRecoveryPolicy.shouldRestartProcess(grace, false, false))
        assertFalse(StuckCleanupRecoveryPolicy.shouldRestartProcess(grace, true, true))
        assertTrue(StuckCleanupRecoveryPolicy.shouldRestartProcess(grace, true, false))
        assertTrue(StuckCleanupRecoveryPolicy.shouldRestartProcess(grace * 3L, true, false))
    }
}
