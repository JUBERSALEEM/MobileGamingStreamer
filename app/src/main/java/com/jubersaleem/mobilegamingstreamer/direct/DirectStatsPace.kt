package com.jubersaleem.mobilegamingstreamer.direct

/**
 * How often the Direct control plane polls WATCHING/VIEWS/TIME (pure).
 *
 * The old fixed 60 s "crawl" was chosen for worst-case quota, but it made
 * the dashboard feel broken — the numbers barely moved while a stream was
 * obviously running (device-reported). The real quota picture: a stats
 * poll costs 1 unit, while the chat poll costs 5 units every few seconds,
 * so a 15–30 s stats pace adds trivially to the session budget.
 *
 * Pace:
 * - [FAST_MS] for the first [FAST_WINDOW_MS] after the control plane
 *   starts (the window where the user is staring at the numbers);
 * - [STEADY_MS] afterwards (twice as often as the old crawl);
 * - [BACKOFF_MS] once [MAX_SOFT_FAILS] consecutive polls soft-fail
 *   (gateway interception, auth, quota): stop burning requests against a
 *   path that is not answering until it recovers — the counter resets on
 *   the first successful poll.
 *
 * Pure Kotlin with no Android dependencies.
 */
object DirectStatsPace {
    /** Poll cadence while the stream just went live (numbers moving). */
    const val FAST_MS = 15_000L

    /** Steady-state cadence for the rest of the session. */
    const val STEADY_MS = 30_000L

    /** Cadence while the network/API path is failing. */
    const val BACKOFF_MS = 90_000L

    /** How long the fast window lasts since the control plane started. */
    const val FAST_WINDOW_MS = 180_000L

    /** Consecutive soft failures before the pace backs off. */
    const val MAX_SOFT_FAILS = 3

    /**
     * The sleep before the next poll: [elapsedSinceStartMs] is the wall
     * time since the control plane started, [consecutiveSoftFails] the
     * number of soft-failed polls since the last success.
     */
    fun intervalMs(elapsedSinceStartMs: Long, consecutiveSoftFails: Int): Long = when {
        consecutiveSoftFails >= MAX_SOFT_FAILS -> BACKOFF_MS
        elapsedSinceStartMs < FAST_WINDOW_MS -> FAST_MS
        else -> STEADY_MS
    }
}
