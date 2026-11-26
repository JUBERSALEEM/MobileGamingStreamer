package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded reconnect policy for one dual-output pipeline.
 *
 * Before this policy a dropped dual output was FAILED forever: the session
 * stayed PARTLY LIVE and the second audience was gone until the user stopped
 * and restarted by hand. The single-output path has [StreamConnectionPolicy];
 * this object carries the SAME bounds (attempt count, backoff curve, retryable
 * reasons) into the per-output dual rules.
 *
 * Dual-specific rules:
 * - Only [FailureReason.TRANSPORT_FAILED] is retried. An encoder that could
 *   not open cannot be fixed by re-dialling a socket, and an internal error
 *   needs a new session, not an aggressive loop.
 * - Retries run only AFTER startup completed (`dualFullyLive`). Before that,
 *   the startup rule rolls the whole session back — an incomplete set is a
 *   user-visible failure, not something to paper over with retries.
 * - The attempt budget is per EPISODE: an episode opens on a transport
 *   failure and closes on a successful connect, so a repeatedly flaky
 *   output still gets a bounded number of chances per drop, not one
 *   budget for its whole life.
 *
 * Pure Kotlin, no Android dependencies, JVM-tested.
 */
object DualReconnectPolicy {

    /** Reconnect attempts allowed per output per failure episode. */
    const val MAX_ATTEMPTS = StreamConnectionPolicy.MAX_ATTEMPTS

    /** Backoff before attempt N: the same proven curve as the shared path. */
    fun retryDelayMs(attempt: Int): Long = StreamConnectionPolicy.retryDelayMs(attempt)

    /**
     * True while an output that has consumed [usedAttempts] retries this
     * episode may try again. The first retry has consumed zero.
     */
    fun canRetry(usedAttempts: Int): Boolean = usedAttempts < MAX_ATTEMPTS

    /** True only for a failure a fresh socket dial can actually fix. */
    fun isRetryable(reason: FailureReason, reasonText: String): Boolean =
        reason == FailureReason.TRANSPORT_FAILED &&
            StreamConnectionPolicy.isRetryableReason(reasonText)

    /** One-line status for a scheduled retry, safe for logs and the dashboard. */
    fun retryingMessage(label: String, attempt: Int): String =
        "$label connection dropped: reconnecting (attempt $attempt of $MAX_ATTEMPTS)"

    /** One-line status when the output's budget is exhausted. */
    fun exhaustedMessage(label: String): String =
        "$label could not reconnect after $MAX_ATTEMPTS attempts. " +
            "The other output keeps running; check this destination's URL, key and network."
}
