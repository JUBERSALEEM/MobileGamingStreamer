package com.jubersaleem.mobilegamingstreamer.capture

/** Per-codec local presentation-timestamp continuity, sampled on the render owner.
 * Does not compare audio and video epochs, measure lip sync, or imply delivery.
 * Non-monotonic codec output can also be legitimate reordering; it is an
 * uncertainty signal, never a reason to reduce quality or stop a stream. */
internal class VideoTimestampEvidence {
    enum class State { UNKNOWN, OBSERVING, LOCAL_PROGRESS, NON_MONOTONIC }
    data class Result(val atMs: Long, val state: State) {
        val recoveryClear: Boolean get() = state == State.LOCAL_PROGRESS
    }
    private var previous: EncoderOutputCounter.Snapshot? = null
    private var previousAt: Long? = null
    private var clearSince: Long? = null

    fun sample(now: Long, current: EncoderOutputCounter.Snapshot): Result {
        val old = previous
        val at = previousAt
        if (now < 0 || at != null && now <= at) {
            previous = null; previousAt = null; clearSince = null
            return Result(now, State.UNKNOWN)
        }
        previous = current; previousAt = now
        if (old == null || at == null || now - at !in 500..5_000 ||
            current.frames < old.frames || current.timestamped < old.timestamped ||
            current.nonMonotonic < old.nonMonotonic) {
            clearSince = null
            return Result(now, State.UNKNOWN)
        }
        if (current.nonMonotonic > old.nonMonotonic) {
            clearSince = null
            return Result(now, State.NON_MONOTONIC)
        }
        val frames = current.frames - old.frames
        val stamped = current.timestamped - old.timestamped
        if (frames <= 0 || stamped != frames || current.lastPtsUs == null ||
            old.lastPtsUs == null || current.lastPtsUs <= old.lastPtsUs) {
            clearSince = null
            return Result(now, State.UNKNOWN)
        }
        if (clearSince == null) clearSince = at
        return Result(now, if (now - checkNotNull(clearSince) >= 6_000) State.LOCAL_PROGRESS else State.OBSERVING)
    }
}
