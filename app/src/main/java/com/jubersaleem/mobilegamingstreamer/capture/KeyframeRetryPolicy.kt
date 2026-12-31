package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded keyframe-request escalation while one transport is withholding video
 * awaiting an IDR. Source-level fix for multi-second "picture stops then pops
 * clear" gaps when a codec ignores a single sync-frame request.
 *
 * Deliberately conservative: never sends a delta frame into a fresh transport,
 * never flushes a stale backlog burst, never restarts the codec, and leaves the
 * existing 20 s socket-progress watchdog as the terminal recovery. Drain-thread
 * confined (one instance per OutputPipeline); pure Kotlin for JVM tests.
 */
internal class KeyframeRetryPolicy(
    private val initialWaitMs: Long = 500L,
    private val escalatedWaitMs: Long = 1_000L,
    private val escalateAfterMs: Long = 2_000L,
    private val maxAwaitingMs: Long = 8_000L
) {
    init {
        require(initialWaitMs > 0L && escalatedWaitMs >= initialWaitMs && escalateAfterMs >= 0L && maxAwaitingMs > 0L)
    }

    private var awaitingSinceMs: Long? = null
    private var lastRequestMs: Long? = null
    private var requests = 0L

    val requestCount: Long get() = requests

    /** Returns true when a sync-frame request should be issued now. */
    fun onAwaiting(nowMs: Long): Boolean {
        currentAwaitingMs = nowMs
        val since = awaitingSinceMs
        if (since == null) {
            awaitingSinceMs = nowMs
            lastRequestMs = null
            requests = 0L
        }
        val minGap = if (nowMs - checkNotNull(awaitingSinceMs) >= escalateAfterMs)
            escalatedWaitMs else initialWaitMs
        val last = lastRequestMs
        if (last != null && nowMs - last < minGap) return false
        lastRequestMs = nowMs
        requests++
        return true
    }

    fun onKeyframeOrResume() {
        awaitingSinceMs = null
        lastRequestMs = null
        requests = 0L
    }

    /** How long video has been withheld awaiting a sync frame; 0 when not withholding. */
    val awaitingDurationMs: Long get() = awaitingSinceMs?.let { currentAwaitingMs - it }?.coerceAtLeast(0L) ?: 0L

    /** Bounded view of the withhold duration at [nowMs], for diagnostics/tests. */
    fun awaitingDurationMs(nowMs: Long): Long =
        awaitingSinceMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L

    /** True once the bounded withhold deadline has elapsed. */
    fun expired(nowMs: Long): Boolean = awaitingDurationMs(nowMs) >= maxAwaitingMs

    @Volatile private var currentAwaitingMs: Long = 0L
}
