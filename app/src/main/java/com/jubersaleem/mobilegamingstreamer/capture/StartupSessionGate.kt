package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Startup-session gate (P1): generation tokens for the GO LIVE → STOP
 * lifecycle on the activity side.
 *
 * STOP must work before the streaming service exists: provisioning,
 * OAuth authorization and the projection-consent picker all run while
 * no service (and therefore no `RtmpBroadcastService` command receiver)
 * is alive to hear a stop broadcast. Every GO LIVE mints a generation
 * via [begin]; every asynchronous completion (provision thread result,
 * consent result, permission result) captures it and proceeds only
 * while [isCurrent] still holds. [cancel] invalidates the live
 * generation so late completions are ignored instead of starting a
 * session the user already stopped; a fresh GO LIVE mints a new
 * generation that is unaffected by the earlier cancellation.
 *
 * Thread-safe (synchronized): the provision worker and the UI thread
 * share it. Pure Kotlin with no Android dependencies.
 */
class StartupSessionGate {
    private var generation = 0L
    private var cancelled = false

    /**
     * Mint a fresh startup generation, invalidating every previous
     * token and clearing any earlier cancellation. Returns the token
     * the new startup's async completions must capture.
     */
    @Synchronized
    fun begin(): Long {
        generation += 1
        cancelled = false
        return generation
    }

    /**
     * Cancel the live generation (STOP while starting). Late
     * completions carrying its token become stale; a later [begin]
     * starts clean.
     */
    @Synchronized
    fun cancel() {
        cancelled = true
    }

    /**
     * True only for the live generation while it is not cancelled.
     * Tokens are minted from 1 up, so 0 (or negative) is never
     * current — including on a fresh gate that minted nothing yet.
     */
    @Synchronized
    fun isCurrent(token: Long): Boolean = token > 0L && token == generation && !cancelled

    /** True once [begin] has minted at least one generation. */
    @Synchronized
    fun hasBegun(): Boolean = generation > 0L
}

/**
 * STOP-before-START latch (P2): the service-side half of lifecycle
 * serialization.
 *
 * `onStartCommand` (START) and the command receiver (STOP) both run on
 * the main thread but arrive through different mechanisms, so a STOP
 * issued just before a START can be fully processed first — and a
 * session-less `stopBroadcast` would then be followed by a start the
 * user already cancelled. Recording the STOP in this latch lets the
 * racing START abort itself instead.
 *
 * The latch is time-bounded ([windowMs]): a STOP with no session must
 * not veto a GO LIVE minutes later. [markStopped] arms it; the next
 * [consumeStart] inside the window returns true (abort the start) and
 * disarms, while a start outside the window proceeds. Repeated STOPs
 * re-arm harmlessly, and repeated checks after one abort proceed (the
 * abort consumes the latch exactly once).
 *
 * Pure Kotlin with no Android dependencies.
 */
class StopPendingLatch(private val windowMs: Long = DEFAULT_WINDOW_MS) {
    private var armedUntilMs: Long = -1L

    /** Arm the latch at [nowMs] (a STOP with no live session). */
    @Synchronized
    fun markStopped(nowMs: Long) {
        armedUntilMs = nowMs + windowMs
    }

    /**
     * True when a start at [nowMs] must abort (a STOP is pending).
     * Consumes the latch exactly once; later starts proceed.
     */
    @Synchronized
    fun consumeStart(nowMs: Long): Boolean {
        if (armedUntilMs < 0L || nowMs >= armedUntilMs) {
            if (armedUntilMs >= 0L && nowMs >= armedUntilMs) armedUntilMs = -1L
            return false
        }
        armedUntilMs = -1L
        return true
    }

    /** True while a recorded STOP still guards the start path. */
    @Synchronized
    fun isArmed(nowMs: Long): Boolean = armedUntilMs >= 0L && nowMs < armedUntilMs

    companion object {
        /** STOP-before-START race window (inter-mechanism skew is ms-scale). */
        const val DEFAULT_WINDOW_MS = 5_000L
    }
}
