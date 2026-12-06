package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.*

// Frozen pre-optimization algorithms, kept as an independent byte-for-byte oracle.
/** One instance per source/session; no widening, crossfeed, voice suppression or lookahead. */
internal class LegacyStereoGameProcessor(sampleRate: Int, private val channels: Int) {
    private val low = FloatArray(channels)
    private val high = FloatArray(channels)
    private val bassAlpha = (1 - exp(-2 * PI * 180 / sampleRate)).toFloat()
    private val clarityAlpha = (1 - exp(-2 * PI * 2500 / sampleRate)).toFloat()
    private var envelope = 0f
    init { require(sampleRate in 8000..192000 && channels in 1..2) }
    fun process(input: ByteArray, settings: AudioStudioSettings): ByteArray {
        val s = settings.validated()
        if (!s.game) return input.copyOf()
        val out = input.copyOf()
        val stride = channels * 2
        var i = 0
        while (i + stride <= out.size) {
            var peak = 0f
            for (c in 0 until channels) peak = max(peak, abs(read(input, i + c * 2)))
            envelope += (peak - envelope) * if (peak > envelope) 0.08f else 0.0005f
            // Linked detector: identical gain on both channels preserves directionality.
            val compression = if (s.gameDynamics && envelope > 24000f) (24000f / envelope).pow(0.35f) else 1f
            for (c in 0 until channels) {
                val x = read(input, i + c * 2)
                low[c] += bassAlpha * (x - low[c]); high[c] += clarityAlpha * (x - high[c])
                write(out, i + c * 2, (x + low[c] * s.gameBass + (x - high[c]) * s.gameClarity) * compression)
            }
            i += stride
        }
        return out
    }
}

/** Post-mix gain/linked peak ceiling. Hard PCM saturation remains even when limiter is bypassed. */
internal class LegacyStreamMasterProcessor(private val channels: Int) {
    init { require(channels in 1..2) }
    @Volatile var peak: Float = 0f; private set
    @Volatile var clippedSamples: Long = 0L; private set
    fun process(input: ByteArray, settings: AudioStudioSettings): ByteArray {
        val s = settings.validated(); val out = input.copyOf(); var blockPeak = 0f
        val stride = channels * 2; var i = 0
        while (i + stride <= out.size) {
            var p = 0f
            for (c in 0 until channels) p = max(p, abs(read(input, i + c * 2) * s.masterGain))
            blockPeak = max(blockPeak, p / 32768f)
            if (p > 32767f) clippedSamples++
            val gain = if (s.limiter && p > 31000f) 31000f / p else 1f
            for (c in 0 until channels) write(out, i + c * 2, read(input, i + c * 2) * s.masterGain * gain)
            i += stride
        }
        peak = blockPeak
        return out
    }
}
private fun read(a: ByteArray, i: Int): Float = ((a[i].toInt() and 255) or (a[i+1].toInt() shl 8)).toShort().toFloat()
private fun write(a: ByteArray, i: Int, x: Float) { val n = x.roundToInt().coerceIn(-32768,32767); a[i]=n.toByte();a[i+1]=(n shr 8).toByte() }
