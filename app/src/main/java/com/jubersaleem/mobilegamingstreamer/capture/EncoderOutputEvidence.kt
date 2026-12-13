package com.jubersaleem.mobilegamingstreamer.capture

/** Counts compressed access units once per codec, before fanout or transport drops.
 * A snapshot is coherent across frames and bytes. The counter never captures media. */
internal class EncoderOutputCounter {
    data class Snapshot(val frames: Long, val bytes: Long, val timestamped: Long = 0,
        val lastPtsUs: Long? = null, val nonMonotonic: Long = 0)
    private var frames = 0L
    private var bytes = 0L
    private var timestamped = 0L
    private var lastPtsUs = -1L
    private var nonMonotonic = 0L
    @Synchronized fun record(size: Int, ptsUs: Long) {
        if (size <= 0) return
        frames++
        bytes += size.toLong()
        if (ptsUs >= 0L) {
            if (lastPtsUs >= 0L && ptsUs <= lastPtsUs) nonMonotonic++
            lastPtsUs = ptsUs
            timestamped++
        }
    }
    @Synchronized fun record(size: Int, ptsUs: Long? = null) {
        record(size, ptsUs ?: -1L)
    }
    @Synchronized fun snapshot() = Snapshot(
        frames, bytes, timestamped, if (lastPtsUs >= 0L) lastPtsUs else null, nonMonotonic
    )
}

/** Bounded deltas; reset/out-of-order/sparse observations are never extrapolated.
 * Output bytes vary with scene and codec rate control: they are not target readback,
 * evidence that a particular command caused a change, or receiver delivery. */
internal class EncoderOutputEvidence {
    data class Window(val startMs: Long, val endMs: Long, val frames: Long, val bytes: Long,
        val encoderGeneration: Long? = null) {
        val fps: Double get() = frames * 1000.0 / (endMs - startMs)
        val bitrateBps: Double get() = bytes * 8_000.0 / (endMs - startMs)
    }
    private var at: Long? = null
    private var previous = EncoderOutputCounter.Snapshot(0, 0)
    private var previousGeneration: Long? = null
    fun sample(now: Long, current: EncoderOutputCounter.Snapshot, encoderGeneration: Long? = null): Window? {
        if (now < 0 || current.frames < 0 || current.bytes < 0) return null
        val start = at
        if (start != null && now <= start) return null
        if (previousGeneration != null &&
            (encoderGeneration == null || encoderGeneration < previousGeneration!!)) return null
        if (start == null || encoderGeneration != previousGeneration) {
            at = now; previous = current; previousGeneration = encoderGeneration; return null
        }
        val elapsed = now - start
        if (current.frames < previous.frames || current.bytes < previous.bytes || elapsed > 15_000) {
            at = now; previous = current; return null
        }
        if (elapsed < 500) return null
        val result = Window(start, now, current.frames - previous.frames, current.bytes - previous.bytes, encoderGeneration)
        at = now; previous = current
        return result
    }
}
