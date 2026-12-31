package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Phase-preserving per-output clock. Unlike a last-frame minimum-gap filter,
 * this does not quantize 60fps to 45fps on 90Hz or 48fps on 144Hz displays.
 * Late frames advance past missed deadlines: never catch up in a hot burst.
 * Render-thread confined; each encoder has its own instance.
 *
 * Media timestamps advance incrementally by the exact number of ideal periods
 * elapsed since the last COMMITTED presentation. That keeps PTS constant-rate
 * across wake jitter, stalls, refused submissions and rate adaptation:
 *  - no sub-microsecond PTS collapse when setFps re-anchors the ideal grid,
 *  - no 2x PTS gap when a submission is refused and retried,
 *  - no catch-up burst when a stalled output resyncs to real time.
 */
internal class OutputFrameClock(fps: Int) {
    private var periodNs = OutputFramePacing.periodNsFor(fps)
    private var slackNs = jitterSlackNs(periodNs)
    private var nextDueNs = 0L
    private var lastPresentNs = 0L
    private var pendingFrame = false
    /** Ideal (jitter-free) deadline of the most recent accepted presentation. */
    private var presentedDueNs = 0L
    /** Anchor of this clock's ideal grid; set once at first presentation and
     *  re-anchored only when this output's own rate changes. */
    private var originNs = 0L
    /** Number of ideal periods elapsed since [originNs] at the last accepted presentation. */
    private var periodsSinceOrigin = 0L
    /** [periodsSinceOrigin] at the last COMMITTED PTS, for incremental steps. */
    private var lastPresentedPeriods = 0L
    /** Per-clock monotonic PTS floor, so one output's pacing never retunes another. */
    private var lastPtsNs = -periodNs

    /** Render-owner-only state, including scheduling phase; not codec readback. */
    internal data class Snapshot(val periodNs: Long, val slackNs: Long, val nextDueNs: Long,
        val lastPresentNs: Long, val pendingFrame: Boolean, val presentedDueNs: Long = 0L,
        val originNs: Long = 0L, val lastPtsNs: Long = -1L, val periodsSinceOrigin: Long = 0L,
        val lastPresentedPeriods: Long = 0L)
    internal fun snapshot(): Snapshot = Snapshot(periodNs, slackNs, nextDueNs,
        lastPresentNs, pendingFrame, presentedDueNs, originNs, lastPtsNs,
        periodsSinceOrigin, lastPresentedPeriods)
    internal fun restore(state: Snapshot) {
        periodNs = state.periodNs; slackNs = state.slackNs; nextDueNs = state.nextDueNs
        lastPresentNs = state.lastPresentNs; pendingFrame = state.pendingFrame
        presentedDueNs = state.presentedDueNs; originNs = state.originNs; lastPtsNs = state.lastPtsNs
        periodsSinceOrigin = state.periodsSinceOrigin
        lastPresentedPeriods = state.lastPresentedPeriods
    }
    /** Ideal presentation deadline for constant-rate media timestamps, never wake jitter. */
    fun lastPresentedDueNs(): Long = presentedDueNs

    /**
     * Constant-rate media timestamp for this clock's most recent presentation,
     * relative to [epochNs] and strictly monotonic for this output alone.
     *
     * Multi-stream/dual-stream regression: taking `maxOf` across heterogeneous
     * output clocks and feeding one shared `lastPtsNs` mixed different ideal
     * grids (e.g. 60 Hz and 30 Hz, or an adapted 45 Hz sibling), producing
     * irregular PTS steps, variable-rate H.264 timing and receiver stutter.
     * Each output now advances on its own ideal grid; outputs that share a
     * codec group start on the same grid and therefore still emit identical PTS.
     */
    fun presentationNs(epochNs: Long): Long {
        if (presentedDueNs <= 0L || originNs <= 0L || epochNs <= 0L) return 0L
        val elapsedPeriods = (periodsSinceOrigin - lastPresentedPeriods).coerceAtLeast(1L)
        val pts = FramePacing.nextPresentationNs(lastPtsNs + elapsedPeriods * periodNs, lastPtsNs)
        lastPtsNs = pts
        lastPresentedPeriods = periodsSinceOrigin
        return pts
    }
    /** Last committed PTS, for rolling back a presentation the encoder refused. */
    internal fun lastPts(): Long = lastPtsNs
    /**
     * A refused submission did not commit its media frame: restore the PTS floor
     * and un-consume the ideal period that would have been committed, WITHOUT
     * rewinding [nextDueNs]/[presentedDueNs]. Rewinding the schedule made the
     * retry immediately due and produced back-to-back fast-forward bursts;
     * leaving scheduling at the post-take state makes the retry wait for its
     * next ideal deadline while still emitting the missed period's PTS (no 2x
     * gap and no burst).
     */
    internal fun rollbackPresentation(previousPtsNs: Long) {
        lastPtsNs = previousPtsNs
        if (periodsSinceOrigin > lastPresentedPeriods) periodsSinceOrigin--
    }
    /** A refused handoff did not consume the pending producer frame; retry next due tick. */
    fun restorePending() { pendingFrame = true }

    fun setFps(fps: Int) {
        val period = OutputFramePacing.periodNsFor(fps)
        if (period == periodNs) return
        periodNs = period; slackNs = jitterSlackNs(period)
        nextDueNs = if (lastPresentNs > 0L) lastPresentNs + period else 0L
        // Anchor this clock's grid at the rate change so its PTS sequence stays
        // constant-rate at the NEW period. Healthy siblings keep their own
        // origin and period, never perturbed by adaptation. Incremental PTS
        // takes the first post-change step of exactly one NEW period, never a
        // sub-microsecond collapse against the old PTS floor.
        originNs = if (lastPresentNs > 0L) lastPresentNs else 0L
        periodsSinceOrigin = 0L
        lastPresentedPeriods = 0L
        presentedDueNs = originNs
    }

    /**
     * Sleep until useful work: a retained producer frame/animation deadline, or
     * the existing static repeat floor. Producer, resize and stop notifications
     * interrupt the wait. Never return zero (Object.wait(0) waits forever).
     * This is not a capture-freshness signal.
     */
    fun nextWakeDelayMs(nowNs: Long, continuous: Boolean = true): Long {
        val deadline = if (pendingFrame || continuous) nextDueNs
            else maxOf(nextDueNs, lastPresentNs + FramePacing.REPEAT_INTERVAL_NS)
        return ((deadline - nowNs + 999_999L) / 1_000_000L).coerceIn(1L, 100L)
    }

    fun take(nowNs: Long, hasNewFrame: Boolean): Boolean {
        pendingFrame = pendingFrame || hasNewFrame
        if (lastPresentNs > 0L) {
            if (!pendingFrame && !FramePacing.isRepeatDue(nowNs, lastPresentNs)) return false
            if (nowNs + slackNs < nextDueNs) return false
        }
        if (originNs == 0L) originNs = nowNs
        if (nextDueNs == 0L || nowNs - nextDueNs > periodNs * 4) {
            // A long stall advances the ideal grid to real time for AV sync;
            // subsequent presentations remain constant-rate from this anchor.
            presentedDueNs = maxOf(nowNs, originNs)
            nextDueNs = nowNs + periodNs
            periodsSinceOrigin = (presentedDueNs - originNs) / periodNs + 1L
        } else if (periodsSinceOrigin > 0L &&
            (nowNs - presentedDueNs) >= 4L * periodNs) {
            // Recover from a multi-period wake stall in ONE resync step instead
            // of incrementing the PTS grid by one period per frame afterwards
            // (which would encode a fast-motion catch-up burst on every output).
            presentedDueNs = nowNs
            nextDueNs = nowNs + periodNs
            periodsSinceOrigin = (presentedDueNs - originNs) / periodNs + 1L
        } else {
            presentedDueNs = nextDueNs
            periodsSinceOrigin++
            do { nextDueNs += periodNs } while (nextDueNs <= nowNs + slackNs)
        }
        lastPresentNs = nowNs
        pendingFrame = false
        return true
    }

    companion object {
        /**
         * Absorb up to 6 ms of wake jitter (at most one third of the frame period)
         * instead of skipping an ideal 60 Hz deadline. A capture frame that arrives
         * a few milliseconds early is latched and presented on its exact ideal
         * deadline, so media PTS steps by exactly one period every frame (no 33 ms
         * gaps / 30 fps stutter on a 60 fps stream). Late frames still advance past
         * missed deadlines without a catch-up burst.
         */
        const val MAX_JITTER_SLACK_NS = 6_000_000L
        internal fun jitterSlackNs(periodNs: Long): Long = minOf(MAX_JITTER_SLACK_NS, periodNs / 3)
    }
}
