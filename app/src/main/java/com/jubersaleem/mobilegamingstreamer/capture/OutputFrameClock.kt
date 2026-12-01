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

    fun take(nowNs: Long, hasNewFrame: Boolean): Boolean {
        if (lastPresentNs > 0L) {
            if (!hasNewFrame && !FramePacing.isRepeatDue(nowNs, lastPresentNs)) return false
            if (nowNs + slackNs < nextDueNs) return false
        }
        if (nextDueNs == 0L || nowNs - nextDueNs > periodNs * 4) {
            nextDueNs = nowNs + periodNs
        } else {
            do { nextDueNs += periodNs } while (nextDueNs <= nowNs + slackNs)
        }
        lastPresentNs = nowNs
        return true
    }
}
