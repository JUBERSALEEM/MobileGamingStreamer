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
        for (i in start until data.size) {
            bytes[(head + count) % bytes.size] = data[i]
            count++
        }
    }

    /** Missing samples are silence for this leg, never a replay of its last packet. */
    fun take(frames: Int): ByteArray {
        require(frames > 0)
        val output = ByteArray(frames * frameBytes)
        val available = minOf(count, output.size)
        for (i in 0 until available) output[i] = bytes[(head + i) % bytes.size]
        head = (head + available) % bytes.size
        count -= available
        return output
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
