package com.jubersaleem.mobilegamingstreamer.capture

/** Bounded PCM FIFO. Packet boundaries are not audio boundaries; retain every
 * unconsumed sample, and discard only complete interleaved channel frames. */
internal class Pcm16FrameReservoir(channels: Int, capacityFrames: Int) {
    private val frameBytes = channels * 2
    private val bytes = ByteArray(capacityFrames * frameBytes)
    private var head = 0
    private var count = 0
    var droppedFrames: Long = 0
        private set

    init { require(channels in 1..2 && capacityFrames > 0) }

    fun append(data: ByteArray) {
        require(data.size % frameBytes == 0)
        val start = (data.size - bytes.size).coerceAtLeast(0)
        val incoming = data.size - start
        val overflow = (count + incoming - bytes.size).coerceAtLeast(0)
        head = (head + overflow) % bytes.size
        count -= overflow
        droppedFrames += (start + overflow) / frameBytes
        // At most two contiguous transfers, including wrap. Counts remain in
        // whole interleaved frames and oldest overflow is still discarded.
        val tail = (head + count) % bytes.size
        val first = minOf(incoming, bytes.size - tail)
        System.arraycopy(data, start, bytes, tail, first)
        System.arraycopy(data, start + first, bytes, 0, incoming - first)
        count += incoming
    }

    /** Missing samples are silence for this leg, never a replay of its last packet. */
    fun take(frames: Int): ByteArray {
        require(frames > 0 && frames <= Int.MAX_VALUE / frameBytes)
        return ByteArray(frames * frameBytes).also { takeInto(frames, it) }
    }

    /** Reusable caller-owned scratch; silence the missing suffix every time. */
    fun takeInto(frames: Int, output: ByteArray) {
        require(frames > 0 && frames <= Int.MAX_VALUE / frameBytes && output.size == frames * frameBytes)
        val needed = output.size
        if (count >= needed && head + needed <= bytes.size) {
            // Fast path: the whole output fits in one contiguous run that is
            // fully available. One copy and no silence fill; byte-identical
            // to the generic path below.
            System.arraycopy(bytes, head, output, 0, needed)
            head = (head + needed) % bytes.size
            count -= needed
            return
        }
        val available = minOf(count, output.size)
        val first = minOf(available, bytes.size - head)
        System.arraycopy(bytes, head, output, 0, first)
        System.arraycopy(bytes, 0, output, first, available - first)
        java.util.Arrays.fill(output, available, output.size, 0.toByte())
        head = (head + available) % bytes.size
        count -= available
    }

    fun clear() { head = 0; count = 0 }
}

/** AAC input timestamps describe sample duration, not whichever callback arrived last. */
internal class PcmSampleClock(private val sampleRate: Int, private val epochUs: Long) {
    private var frames = 0L
    init { require(sampleRate > 0) }
    fun next(frameCount: Int): Long {
        require(frameCount > 0)
        val timestamp = epochUs + frames * 1_000_000L / sampleRate
        frames += frameCount
        return timestamp
    }
    fun skip(frameCount: Long) { require(frameCount >= 0); frames += frameCount }
}
