package com.jubersaleem.mobilegamingstreamer.capture

/** Local AAC codec progress before fanout, not capture-leg, audible or receiver proof.
 * One per encoder owner. The codec callback writes; the render owner samples on
 * its existing cadence. A reset, timestamp regression or gap invalidates the window. */
internal class AudioEncodedProgress {
    enum class State { UNKNOWN, OBSERVING, LOCAL_PROGRESS, STALLED }
    data class Result(val state: State, val atMs: Long, val windowMs: Long = 0, val packets: Long = 0)
    private var packets = 0L
    private var lastPtsUs: Long? = null
    private var discontinuities = 0L
    private var previousAt: Long? = null
    private var previousPackets = 0L
    private var previousPts: Long? = null
    private var previousDiscontinuities = 0L
    private var clearSince: Long? = null

    /** Begin a fresh observation window after input/owner replacement. Codec
     * counters continue, but old progress cannot qualify the new binding. */
    @Synchronized fun resetObservation() {
        previousAt = null
        previousPackets = packets
        previousPts = lastPtsUs
        previousDiscontinuities = discontinuities
        clearSince = null
    }

    /** Codec config and zero-byte output must be filtered by the caller. */
    @Synchronized fun record(size: Int, ptsUs: Long) {
        if (size <= 0 || ptsUs < 0) return
        if (lastPtsUs?.let { ptsUs <= it } == true) discontinuities++
        lastPtsUs = ptsUs
        packets++
    }

    @Synchronized fun sample(nowMs: Long, sampleRate: Int): Result {
        if (nowMs < 0 || sampleRate !in 8000..192000) { clearSince = null; return Result(State.UNKNOWN, nowMs) }
        val previous = previousAt
        if (previous != null && nowMs <= previous) { clearSince = null; return Result(State.UNKNOWN, nowMs) }
        val duration = if (previous == null) 0 else nowMs - previous
        val count = packets - previousPackets
        val startPts = previousPts
        val span = if (startPts == null || lastPtsUs == null) null else checkNotNull(lastPtsUs) - startPts
        val broken = previous == null || duration !in 500..5000 || count < 0 ||
            previousDiscontinuities != discontinuities
        previousAt = nowMs; previousPackets = packets; previousPts = lastPtsUs
        previousDiscontinuities = discontinuities
        if (broken) { clearSince = null; return Result(State.UNKNOWN, nowMs) }
        if (count == 0L) { clearSince = null; return Result(State.STALLED, nowMs, duration, count) }
        val expected = sampleRate.toDouble() * duration / (1024.0 * 1000.0)
        if (count < expected * .7 || span == null || span < duration * 700L || span > duration * 1500L) {
            clearSince = null
            return Result(State.UNKNOWN, nowMs, duration, count)
        }
        if (clearSince == null) clearSince = previous
        return Result(if (nowMs - checkNotNull(clearSince) >= 6000) State.LOCAL_PROGRESS else State.OBSERVING,
            nowMs, duration, count)
    }
}
