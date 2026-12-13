package com.jubersaleem.mobilegamingstreamer.capture

/** Local AAC codec progress before fanout, not capture-leg, audible or receiver proof.
 * One per encoder owner. The codec callback writes; the render owner samples on
 * its existing cadence. A reset, timestamp regression or gap invalidates the window. */
internal class AudioEncodedProgress {
    enum class State { UNKNOWN, OBSERVING, LOCAL_PROGRESS, STALLED }
    data class Result(val state: State, val atMs: Long, val windowMs: Long = 0, val packets: Long = 0)
    private var packets = 0L
    private var lastPtsUs = -1L
    private var discontinuities = 0L
    private var previousAt = -1L
    private var previousPackets = 0L
    private var previousPts = -1L
    private var previousDiscontinuities = 0L
    private var clearSince = -1L

    /** Begin a fresh observation window after input/owner replacement. Codec
     * counters continue, but old progress cannot qualify the new binding. */
    @Synchronized fun resetObservation() {
        previousAt = -1L
        previousPackets = packets
        previousPts = lastPtsUs
        previousDiscontinuities = discontinuities
        clearSince = -1L
    }

    /** Codec config and zero-byte output must be filtered by the caller. */
    @Synchronized fun record(size: Int, ptsUs: Long) {
        if (size <= 0 || ptsUs < 0L) return
        if (lastPtsUs >= 0L && ptsUs <= lastPtsUs) discontinuities++
        lastPtsUs = ptsUs
        packets++
    }

    @Synchronized fun sample(nowMs: Long, sampleRate: Int): Result {
        if (nowMs < 0 || sampleRate !in 8000..192000) { clearSince = -1L; return Result(State.UNKNOWN, nowMs) }
        val previous = previousAt
        if (previous >= 0L && nowMs <= previous) { clearSince = -1L; return Result(State.UNKNOWN, nowMs) }
        val duration = if (previous < 0L) 0L else nowMs - previous
        val count = packets - previousPackets
        val startPts = previousPts
        val span = if (startPts < 0L || lastPtsUs < 0L) -1L else lastPtsUs - startPts
        val broken = previous < 0L || duration !in 500..5000 || count < 0 ||
            previousDiscontinuities != discontinuities
        previousAt = nowMs; previousPackets = packets; previousPts = lastPtsUs
        previousDiscontinuities = discontinuities
        if (broken) { clearSince = -1L; return Result(State.UNKNOWN, nowMs) }
        if (count == 0L) { clearSince = -1L; return Result(State.STALLED, nowMs, duration, count) }
        val expected = sampleRate.toDouble() * duration / (1024.0 * 1000.0)
        if (count < expected * .7 || span < duration * 700L || span > duration * 1500L) {
            clearSince = -1L
            return Result(State.UNKNOWN, nowMs, duration, count)
        }
        if (clearSince < 0L) clearSince = previous
        return Result(if (nowMs - clearSince >= 6000) State.LOCAL_PROGRESS else State.OBSERVING,
            nowMs, duration, count)
    }
}
