package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForceRenderRetryPolicyTest {
    @Test fun failuresAreSpacedBoundedAndResetOnlyByNewTargetOrSession() {
        val retry = ForceRenderRetryPolicy()
        assertTrue(retry.tryStart(1, 30, 100))
        assertFalse(retry.tryStart(1, 30, 5_099))
        assertTrue(retry.tryStart(1, 30, 5_100))
        assertFalse(retry.tryStart(1, 30, 5_099))
        assertTrue(retry.tryStart(1, 30, 10_100))
        assertTrue(retry.exhausted(1, 30))
        assertFalse(retry.tryStart(1, 30, 999_999))
        assertTrue(retry.tryStart(1, 15, 999_999))
        assertFalse(retry.exhausted(1, 15))
        assertTrue(retry.tryStart(2, 15, 1_000_000))
    }
    @Test fun alternatingTargetsDoesNotResetFailuresButSetterReturnAllowsFutureChanges() {
        val retry = ForceRenderRetryPolicy()
        assertTrue(retry.tryStart(1, 30, 0))
        assertTrue(retry.tryStart(1, 15, 1))
        assertFalse(retry.tryStart(1, 30, 2))
        assertTrue(retry.tryStart(1, 30, 5_000))
        assertTrue(retry.tryStart(1, 30, 10_000))
        assertFalse(retry.tryStart(1, 30, 20_000))
        retry.returned(1, 15)
        assertTrue(retry.tryStart(1, 15, 2))
        assertFalse(retry.tryStart(1, 30, 20_000))
        assertTrue(retry.tryStart(2, 30, 20_000))
    }
    @Test fun targetHistoryIsBoundedAndDoesNotEvictFailures() {
        val retry = ForceRenderRetryPolicy()
        for (fps in 1..ForceRenderRetryPolicy.MAX_TRACKED_TARGETS) assertTrue(retry.tryStart(1, fps, 0))
        assertFalse(retry.tryStart(1, 100, 10_000))
        assertTrue(retry.exhausted(1, 100))
        assertFalse(retry.tryStart(1, 1, 1))
        retry.returned(1, 1)
        assertTrue(retry.tryStart(1, 100, 10_000))
    }
    @Test fun invalidIdentityTargetOrTimeCannotConsumeAnAttempt() {
        val retry = ForceRenderRetryPolicy()
        assertFalse(retry.tryStart(0, 30, 0))
        assertFalse(retry.tryStart(1, 0, 0))
        assertFalse(retry.tryStart(1, -1, 0))
        assertFalse(retry.tryStart(1, 30, -1))
        assertTrue(retry.tryStart(1, 30, 0))
    }
}
