package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Timing rules for the shared render loop, free of Android types so they
 * are unit tested on the JVM.
 *
 * Why this exists: the capture surface only signals a frame when the
 * screen content changes. On a static screen the encoders received no
 * input at all, so an output could never produce media and never reach
 * LIVE. The renderer therefore re-sends the last frame at a fixed cadence.
 *
 * Presentation times come from the monotonic clock, one timebase for every
 * frame. Mixing the producer's timestamps with the clock could make
 * encoder time go backwards, and the FLV timestamps derived from it would
 * then be wrong.
 */
object FramePacing {

    /** Longest gap between two presented frames: a 10 fps floor. */
    const val REPEAT_INTERVAL_NS = 100_000_000L

    /** Smallest step between two presentation times (1 microsecond). */
    const val MIN_STEP_NS = 1_000L

    /**
     * Whether a presentation is due with no new capture frame. Before the
     * first capture frame the caller presents black at the same cadence, so
     * the encoders get input even when the screen never changes.
     */
    fun isRepeatDue(nowNs: Long, lastPresentNs: Long): Boolean =
        nowNs - lastPresentNs >= REPEAT_INTERVAL_NS

    /**
     * The presentation time for the next frame. Never earlier than the last
     * one, and strictly later by at least [MIN_STEP_NS].
     */
    fun nextPresentationNs(nowNs: Long, lastPtsNs: Long): Long {
        // Codec and transport timestamps are truncated to microseconds. A
        // positive but sub-microsecond increase can otherwise repeat the same
        // PTS and make distinct frames impossible to correlate.
        require(lastPtsNs <= Long.MAX_VALUE - MIN_STEP_NS) { "presentation clock exhausted" }
        return maxOf(nowNs, lastPtsNs + MIN_STEP_NS)
    }
}
