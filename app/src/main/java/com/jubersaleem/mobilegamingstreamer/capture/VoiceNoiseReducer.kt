package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Microphone-only, streaming fan/room-noise reduction. Not acoustic echo cancellation
 * or an ML voice separator: a fan and a quiet voice can occupy the same frequencies.
 *
 * A gentle low-pass reduces ultrasonic/high-frequency hiss without a telephone-band
 * cutoff. A 10 ms RMS side chain tracks the minimum level over eight 200 ms buckets,
 * then drives a bounded downward expander. Gain is stereo-linked, never hard zero,
 * and uses fast opening / slow closing / a speech hold to protect word boundaries.
 * The signal is not buffered: only the detector uses a window. All state survives
 * arbitrary PCM callback sizes; no FFT/native library, disk, network or extra recorder.
 *
 * The speaker-compatible profile deliberately limits reduction to 6 dB so distant
 * acoustic teammate speech is not aggressively gated. Normal microphone routes use
 * at most 14 dB. These are attenuation bounds, NOT measured real-world improvements.
 */
internal class VoiceNoiseReducer(
    private val sampleRate: Int,
    private val channels: Int,
    preserveSpeakerPlayback: Boolean = false
) {
    private val stride = channels * 2
    private val windowFrames = (sampleRate / 100).coerceAtLeast(1)
    private val lowPassRate = (1.0 - exp(-2.0 * PI * minOf(7_500.0, sampleRate * 0.40) / sampleRate)).toFloat()
    private val filter = FloatArray(channels)
    private val bucketMinima = FloatArray(8) { Float.POSITIVE_INFINITY }
    private var bucket = 0
    private var windowsInBucket = 0
    private var frames = 0
    private var power = 0.0
    private var noiseRms = 0.001f
    private var observedWindows = 0
    private var holdWindows = 0
    private var targetGain = 1f
    private var gain = 1f
    private val floor = 10f.pow(-(if (preserveSpeakerPlayback) 6f else 14f) / 20f)
    private val openRate = (1.0 - exp(-1.0 / (sampleRate * 0.002))).toFloat()
    private val closeRate = (1.0 - exp(-1.0 / (sampleRate * 0.180))).toFloat()

    /** Detector confidence only, not a promise that the signal is a human voice. */
    var speechLikely: Boolean = false
        private set

    init {
        require(sampleRate >= 8_000 && (channels == 1 || channels == 2))
    }

    fun process(input: ByteArray, offset: Int = 0, size: Int = input.size - offset): ByteArray {
        require(offset >= 0 && offset <= input.size && size >= 0 && size <= input.size - offset)
        val n = size - size % stride
        val out = ByteArray(n)
        if (n > 0) {
            System.arraycopy(input, offset, out, 0, n)
            processInPlace(out, n)
        }
        return out
    }

    fun processInPlace(pcm: ByteArray, length: Int = pcm.size) {
        val n = length.coerceIn(0, pcm.size) - (length.coerceIn(0, pcm.size) % stride)
        var i = 0
        while (i < n) {
            var framePower = 0.0
            gain += (targetGain - gain) * if (targetGain > gain) openRate else closeRate
            for (channel in 0 until channels) {
                val at = i + channel * 2
                val raw = ((pcm[at].toInt() and 255) or (pcm[at + 1].toInt() shl 8)).toShort().toFloat()
                filter[channel] += lowPassRate * (raw - filter[channel])
                val normalized = filter[channel] / 32768f
                framePower += normalized * normalized
                val value = (filter[channel] * gain).roundToInt().coerceIn(-32768, 32767)
                pcm[at] = value.toByte()
                pcm[at + 1] = (value shr 8).toByte()
            }
            power += framePower / channels
            frames++
            if (frames == windowFrames) {
                updateDetector(sqrt(power / frames).toFloat())
                power = 0.0
                frames = 0
            }
            i += stride
        }
    }

    private fun updateDetector(rms: Float) {
        observedWindows++
        bucketMinima[bucket] = minOf(bucketMinima[bucket], rms)
        windowsInBucket++
        // A ceiling bounds learning of sustained speech; a floor prevents division by zero.
        // This is deliberately not a claim that stationary vowels can be separated from fans.
        var minBucket = bucketMinima[0]
        for (idx in 1 until bucketMinima.size) {
            val v = bucketMinima[idx]
            if (v < minBucket) minBucket = v
        }
        val candidate = minBucket.coerceIn(0.0003f, 0.02f)
        noiseRms += (candidate - noiseRms) * if (candidate < noiseRms) 0.12f else 0.025f
        val snrDb = (20.0 * log10((rms / noiseRms.coerceAtLeast(0.0003f)).coerceAtLeast(0.0001f).toDouble())).toFloat()
        if (snrDb >= 10f) holdWindows = 18 // 180 ms across syllable gaps
        else if (holdWindows > 0) holdWindows--
        speechLikely = snrDb >= 8f || holdWindows > 0
        // Observe startup without a hard calibration mute. A brief quiet start helps learning.
        targetGain = if (observedWindows < 30 || holdWindows > 0) {
            1f
        } else {
            val openness = ((snrDb - 2f) / 10f).coerceIn(0f, 1f)
            floor + (1f - floor) * openness * openness * (3f - 2f * openness)
        }
        if (windowsInBucket == 20) {
            windowsInBucket = 0
            bucket = (bucket + 1) % bucketMinima.size
            bucketMinima[bucket] = Float.POSITIVE_INFINITY
        }
    }
}
