package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Phase-preserving per-output clock. Unlike a last-frame minimum-gap filter,
 * this does not quantize 60fps to 45fps on 90Hz or 48fps on 144Hz displays.
 * Late frames advance past missed deadlines: never catch up in a hot burst.
 * Render-thread confined; each encoder has its own instance.
 */
internal class OutputFrameClock(fps: Int) {
    private var periodNs = OutputFramePacing.periodNsFor(fps)
    private var slackNs = jitterSlackNs(periodNs)
    private var nextDueNs = 0L
    private var lastPresentNs = 0L
    private var pendingFrame = false
    /** Ideal (jitter-free) deadline of the most recent accepted presentation. */
    private var presentedDueNs = 0L

    /** Render-owner-only state, including scheduling phase; not codec readback. */
    internal data class Snapshot(val periodNs: Long, val slackNs: Long, val nextDueNs: Long,
        val lastPresentNs: Long, val pendingFrame: Boolean, val presentedDueNs: Long = 0L)
    internal fun snapshot(): Snapshot = Snapshot(periodNs, slackNs, nextDueNs,
        lastPresentNs, pendingFrame, presentedDueNs)
    internal fun restore(state: Snapshot) {
        periodNs = state.periodNs; slackNs = state.slackNs; nextDueNs = state.nextDueNs
        lastPresentNs = state.lastPresentNs; pendingFrame = state.pendingFrame
        presentedDueNs = state.presentedDueNs
    }
    /** Ideal presentation deadline for constant-rate media timestamps, never wake jitter. */
    fun lastPresentedDueNs(): Long = presentedDueNs
    /** A refused handoff did not consume the pending producer frame; retry next due tick. */
    fun restorePending() { pendingFrame = true }

    fun setFps(fps: Int) {
        val period = OutputFramePacing.periodNsFor(fps)
        if (period == periodNs) return
        periodNs = period; slackNs = jitterSlackNs(period)
        nextDueNs = if (lastPresentNs > 0) lastPresentNs + period else 0L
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
        if (nextDueNs == 0L || nowNs - nextDueNs > periodNs * 4) {
            presentedDueNs = nowNs
            nextDueNs = nowNs + periodNs
        } else {
            presentedDueNs = nextDueNs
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
