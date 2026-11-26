package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dual-output reconnect policy (pure).
 *
 * Pins the contract the engine and service rely on when a dual output's
 * transport drops after startup: transport failures retry on the shared
 * backoff curve, everything else does not, and the budget reads the
 * pipeline's own startAttempts so no second bookkeeping can drift.
 */
class DualReconnectPolicyTest {

    @Test
    fun aFreshEpisodeHasItsFullBudget() {
        assertTrue("zero consumed retries may retry", DualReconnectPolicy.canRetry(0))
    }

    @Test
    fun theBudgetIsBoundedLikeTheSharedPath() {
        assertEquals(StreamConnectionPolicy.MAX_ATTEMPTS, DualReconnectPolicy.MAX_ATTEMPTS)
        // Exactly MAX_ATTEMPTS retries are allowed per episode.
        assertTrue(DualReconnectPolicy.canRetry(DualReconnectPolicy.MAX_ATTEMPTS - 1))
        assertFalse(DualReconnectPolicy.canRetry(DualReconnectPolicy.MAX_ATTEMPTS))
    }

    @Test
    fun theBackoffMatchesTheSharedCurve() {
        for (attempt in 1..5) {
            assertEquals(
                StreamConnectionPolicy.retryDelayMs(attempt),
                DualReconnectPolicy.retryDelayMs(attempt)
            )
        }
    }

    @Test
    fun onlyTransportFailuresRetry() {
        assertTrue(
            DualReconnectPolicy.isRetryable(
                FailureReason.TRANSPORT_FAILED, "the stream connection dropped"
            )
        )
        assertFalse(DualReconnectPolicy.isRetryable(FailureReason.ENCODER_UNAVAILABLE, ""))
        assertFalse(DualReconnectPolicy.isRetryable(FailureReason.CAPTURE_LOST, ""))
        assertFalse(DualReconnectPolicy.isRetryable(FailureReason.INTERNAL, ""))
    }

    @Test
    fun terminalSocketReasonsDoNotRetry() {
        assertFalse(
            DualReconnectPolicy.isRetryable(
                FailureReason.TRANSPORT_FAILED, "auth failed for this key"
            )
        )
        assertFalse(
            DualReconnectPolicy.isRetryable(
                FailureReason.TRANSPORT_FAILED, "endpoint malformed"
            )
        )
    }

    @Test
    fun messagesNameTheOutputAndStayKeyless() {
        val retry = DualReconnectPolicy.retryingMessage("Kick", 2)
        assertTrue(retry.contains("Kick"))
        assertTrue(retry.contains("attempt 2 of ${DualReconnectPolicy.MAX_ATTEMPTS}"))
        val exhausted = DualReconnectPolicy.exhaustedMessage("Kick")
        assertTrue(exhausted.contains("Kick"))
        assertTrue(exhausted.contains("${DualReconnectPolicy.MAX_ATTEMPTS} attempts"))
        for (text in listOf(retry, exhausted)) {
            assertFalse(text.contains("rtmp://"))
            assertFalse(text.contains("rtmps://"))
        }
    }
}
