package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 reconnect schedule. Pure: attempts in, delays out — the session
 * driver owns timers/threads, this owns the math. Exponential from
 * [BASE_DELAY_MS], doubling per attempt, capped at [MAX_DELAY_MS],
 * with caller-supplied jitter (deterministic in tests, random on
 * device) so a fleet of reconnects never thunders.
 */
object ChatBackoff {
    const val BASE_DELAY_MS = 2_000L
    const val MAX_DELAY_MS = 60_000L

    /**
     * Idle resolution cadence (quota-optimization follow-up): when NO
     * streaming session is bound (sessionMode == null) and no live chat
     * is resolvable yet, re-resolution waits this long instead of the
     * 60 s reconnect backoff. Every retry is a real liveBroadcasts.list
     * (1 unit), so an app left open on a chat surface with no stream
     * burns ~60 units/h on the reconnect ladder but only 6 units/h on
     * the idle cadence. A bound session (bindSessionMode) flips the
     * worker back to the fast ladder so a broadcast that starts mid-
     * session is attached quickly.
     */
    const val IDLE_RESOLVE_DELAY_MS = 600_000L

    /**
     * Delay before attempt [attempt] (1-based; attempt ≤ 0 behaves as
     * 1). [jitterMs] adds 0..jitterMs on top, still honoring the cap.
     */
    fun delayFor(attempt: Int, jitterMs: Long = 0L): Long {
        val safeAttempt = attempt.coerceAtLeast(1)
        var delay = BASE_DELAY_MS
        repeat((safeAttempt - 1).coerceAtMost(10)) {
            delay = (delay * 2).coerceAtMost(MAX_DELAY_MS)
        }
        val jitter = jitterMs.coerceAtLeast(0L)
        return (delay + jitter).coerceAtMost(MAX_DELAY_MS + jitter)
    }
}
