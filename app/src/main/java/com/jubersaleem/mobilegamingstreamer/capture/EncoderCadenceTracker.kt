package com.jubersaleem.mobilegamingstreamer.capture

/** Owner-thread confined, bounded counter-delta observation for one live codec.
 * Counts codec output events, not unique captured frames, input cadence, bitrate,
 * delivered packets, or receiver playback. A zero rate can be static content.
 * Never feeds a policy without additional evidence of the workload and demand. */
internal class EncoderCadenceTracker {
    data class Observation(val atMs: Long, val windowMs: Long, val encodedFrames: Long, val fps: Double,
        val encoderGeneration: Long? = null)
    private var previousAt: Long? = null
    private var previousCount = 0L

    fun sample(nowMs: Long, total: Long): Observation? {
        if (nowMs < 0 || total < 0) return null
        val previous = previousAt
        if (previous == null) {
            previousAt = nowMs
            previousCount = total
            return null
        }
        if (nowMs <= previous) return null
        val elapsed = nowMs - previous
        if (total < previousCount || elapsed > 15_000L) {
            previousAt = nowMs
            previousCount = total
            return null
        }
        // Keep a usable baseline if called repeatedly within the same short window.
        if (elapsed < 500L) return null
        val delta = total - previousCount
        previousAt = nowMs
        previousCount = total
        return Observation(nowMs, elapsed, delta, delta * 1000.0 / elapsed)
    }
}
