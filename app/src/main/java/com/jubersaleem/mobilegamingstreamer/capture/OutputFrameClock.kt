package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Phase-preserving per-output clock. Unlike a last-frame minimum-gap filter,
 * this does not quantize 60fps to 45fps on 90Hz or 48fps on 144Hz displays.
 * Late frames advance past missed deadlines: never catch up in a hot burst.
 * Render-thread confined; each encoder has its own instance.
 */
internal class OutputFrameClock(fps: Int) {
    private val periodNs = OutputFramePacing.periodNsFor(fps)
    private val slackNs = minOf(1_000_000L, periodNs / 10)
    private var nextDueNs = 0L
    private var lastPresentNs = 0L
    private var pendingFrame = false

    /** Wake at a nearby deadline instead of quantizing every output to an8ms poll. */
    fun nextWakeDelayMs(nowNs: Long): Long =
        if (nextDueNs > nowNs) ((nextDueNs - nowNs + 999_999L) / 1_000_000L).coerceIn(1L, 8L)
        else 8L

    fun take(nowNs: Long, hasNewFrame: Boolean): Boolean {
        pendingFrame = pendingFrame || hasNewFrame
        if (lastPresentNs > 0L) {
            if (!pendingFrame && !FramePacing.isRepeatDue(nowNs, lastPresentNs)) return false
            if (nowNs + slackNs < nextDueNs) return false
        }
        if (nextDueNs == 0L || nowNs - nextDueNs > periodNs * 4) {
            nextDueNs = nowNs + periodNs
        } else {
            do { nextDueNs += periodNs } while (nextDueNs <= nowNs + slackNs)
        }
        lastPresentNs = nowNs
        pendingFrame = false
        return true
    }
}
