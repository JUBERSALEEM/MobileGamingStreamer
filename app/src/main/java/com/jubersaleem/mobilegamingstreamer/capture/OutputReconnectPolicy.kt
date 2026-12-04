package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded, independent reconnection for ONE output (dual sessions).
 *
 * Pure policy: no clock, no threads, no sockets. The engine asks it what to
 * do after an output loses its transport, and schedules the answer itself.
 *
 * Rules, each enforced by [decide]:
 * - Only a recoverable failure is retried ([FailureReason.isRecoverable]).
 *   Authentication, encoder, capture and internal faults are permanent:
 *   repeating them repeats the fault.
 * - At most [MAX_ATTEMPTS] attempts per outage. The count resets only when the
 *   output is LIVE again ([PipelineLifecycle.onMediaSent]), so a flapping
 *   endpoint cannot retry forever.
 * - Delays grow exponentially from [BASE_DELAY_MS] and stop at [MAX_DELAY_MS].
 * - An attempt that has not connected within [ATTEMPT_TIMEOUT_MS] counts as a
 *   failed attempt.
 *
 * The retry always reuses the output's own endpoint and key. Nothing here can
 * select a different destination, orientation or credential.
 */
object OutputReconnectPolicy {
    const val MAX_ATTEMPTS = 5
    const val BASE_DELAY_MS = 2_000L
    const val MAX_DELAY_MS = 30_000L
    const val ATTEMPT_TIMEOUT_MS = 20_000L

    sealed interface Decision {
        /** Schedule attempt number [attempt] (1-based) after [delayMs]. */
        data class Retry(val attempt: Int, val delayMs: Long) : Decision

        /** Stop retrying. The output becomes FAILED with [reason]. */
        data class GiveUp(val reason: FailureReason, val why: String) : Decision
    }

    /**
     * What to do after an output failed with [reason], having already used
     * [attemptsUsed] attempts in the current outage.
     */
    fun decide(reason: FailureReason, attemptsUsed: Int): Decision = when {
        !reason.isRecoverable ->
            Decision.GiveUp(reason, "not retryable: ${reason.describe()}")
        attemptsUsed >= MAX_ATTEMPTS ->
            Decision.GiveUp(reason, "retry budget of $MAX_ATTEMPTS attempts is spent")
        else -> {
            val next = attemptsUsed + 1
            Decision.Retry(attempt = next, delayMs = delayFor(next))
        }
    }

    /** Backoff before attempt [attempt] (1-based): 2 s, 4 s, 8 s, 16 s, 30 s. */
    fun delayFor(attempt: Int): Long {
        require(attempt >= 1) { "attempt is 1-based" }
        // Guard the shift: beyond ~20 doublings the cap always applies.
        if (attempt - 1 >= 20) return MAX_DELAY_MS
        val exponential = BASE_DELAY_MS shl (attempt - 1)
        return minOf(exponential, MAX_DELAY_MS)
    }
}
