package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.*

/** Immutable, bounded DSP parameters. No Android ownership or capture lifecycle here. */
data class AudioStudioSettings(
    val microphone: Boolean = true,
    val noiseReduction: Boolean = true,
    val autoGain: Boolean = true,
    val clarity: Boolean = true,
    val micGain: Float = 1f,
    val game: Boolean = false,
    val gameBass: Float = 0f,
    val gameClarity: Float = 0f,
    val gameDynamics: Boolean = false,
    val gameGain: Float = 1f,
    val masterGain: Float = 1f,
    val limiter: Boolean = true,
    val noiseMix: Float = 1f,
    val voiceFocus: Boolean = true
) {
    fun validated() = copy(noiseMix = safe(noiseMix,0f,1f,1f),
        micGain = safe(micGain, 0f, 2f, 1f), gameGain = safe(gameGain, 0f, 2f, 1f),
        masterGain = safe(masterGain, 0f, 1.5f, 1f),
        gameBass = safe(gameBass, -0.25f, 0.25f, 0f),
        gameClarity = safe(gameClarity, -0.2f, 0.2f, 0f))
    companion object {
        internal fun safe(x: Float, lo: Float, hi: Float, fallback: Float) = if (x.isFinite()) x.coerceIn(lo, hi) else fallback
        fun microphonePreset(name: String) = when (name) {
            "Natural" -> AudioStudioSettings(noiseReduction = false, autoGain = false, clarity = false)
            "Strong Noise Reduction" -> AudioStudioSettings(autoGain = false)
            else -> AudioStudioSettings(noiseMix = 0.65f)
        }
        fun gamePreset(name: String) = when (name) {
            "Competitive Gaming" -> AudioStudioSettings(game = true, gameBass = -0.08f, gameClarity = 0.08f)
            "Immersive Gaming" -> AudioStudioSettings(game = true, gameBass = 0.15f, gameClarity = 0.04f)
            else -> AudioStudioSettings(game = true, gameBass = 0.04f, gameDynamics = true)
        }
    }
}

enum class AudioProcessingState { ACTIVE, UNSUPPORTED, BYPASSED, DISABLED, ERROR }

/** One instance per source/session; no widening, crossfeed, voice suppression or lookahead. */
class StereoGameProcessor(sampleRate: Int, private val channels: Int) {
    private val low = FloatArray(channels)
    private val high = FloatArray(channels)
    private val bassAlpha = (1 - exp(-2 * PI * 180 / sampleRate)).toFloat()
    private val clarityAlpha = (1 - exp(-2 * PI * 2500 / sampleRate)).toFloat()
    private var envelope = 0f
    init { require(sampleRate in 8000..192000 && channels in 1..2) }
    /** Public copy-preserving API for caller-owned buffers. */
    fun process(input: ByteArray, settings: AudioStudioSettings): ByteArray = processOwned(input.copyOf(), settings)

    /** Input is exclusively owned by this producer until it enqueues it. */
    internal fun processOwned(out: ByteArray, settings: AudioStudioSettings): ByteArray {
        // Zero-allocation sanitization of exactly the fields the chain uses; same
        // bounds as validated(). Settings are already sanitized at load/save time, so
        // the hot per-frame path must not re-copy this immutable settings class.
        if (!settings.game) return out
        val gameBass = AudioStudioSettings.safe(settings.gameBass, -0.25f, 0.25f, 0f)
        val gameClarity = AudioStudioSettings.safe(settings.gameClarity, -0.2f, 0.2f, 0f)
        val gameDynamics = settings.gameDynamics
        val input = out
        val stride = channels * 2
        var i = 0
        while (i + stride <= out.size) {
            val x0 = read(input, i)
            val x1 = if (channels == 2) read(input, i + 2) else 0f
            val peak = if (channels == 2) max(abs(x0), abs(x1)) else abs(x0)
            envelope += (peak - envelope) * if (peak > envelope) 0.08f else 0.0005f
            // Linked detector: identical gain on both channels preserves directionality.
            val compression = if (gameDynamics && envelope > 24000f) (24000f / envelope).pow(0.35f) else 1f
            low[0] += bassAlpha * (x0 - low[0]); high[0] += clarityAlpha * (x0 - high[0])
            write(out, i, (x0 + low[0] * gameBass + (x0 - high[0]) * gameClarity) * compression)
            if (channels == 2) {
                low[1] += bassAlpha * (x1 - low[1]); high[1] += clarityAlpha * (x1 - high[1])
                write(out, i + 2, (x1 + low[1] * gameBass + (x1 - high[1]) * gameClarity) * compression)
            }
            i += stride
        }
        return out
    }
}

/** Post-mix gain/linked peak ceiling. Hard PCM saturation remains even when limiter is bypassed. */
class StreamMasterProcessor(private val channels: Int) {
    init { require(channels in 1..2) }
    @Volatile var peak: Float = 0f; private set
    @Volatile var clippedSamples: Long = 0L; private set
    /** Public API preserves the caller's input. */
    fun process(input: ByteArray, settings: AudioStudioSettings): ByteArray = processOwned(input.copyOf(), settings)
    /** The mixer owns this fresh output; it is not reused after encoder submission. */
    internal fun processOwned(out: ByteArray, settings: AudioStudioSettings): ByteArray {
        val input = out
        // Zero-allocation sanitization of exactly the fields the chain uses; same
        // bounds as validated().
        val masterGain = AudioStudioSettings.safe(settings.masterGain, 0f, 1.5f, 1f)
        val limiter = settings.limiter
        var blockPeak = 0f
        val stride = channels * 2; var i = 0
        while (i + stride <= out.size) {
            val x0 = read(input, i)
            val x1 = if (channels == 2) read(input, i + 2) else 0f
            val g0 = x0 * masterGain
            val g1 = x1 * masterGain
            val p0 = abs(g0)
            val p = if (channels == 2) max(p0, abs(g1)) else p0
            blockPeak = max(blockPeak, p / 32768f)
            if (p > 32767f) clippedSamples++
            val gain = if (limiter && p > 31000f) 31000f / p else 1f
            if (masterGain != 1f || gain != 1f) {
                write(out, i, g0 * gain)
                if (channels == 2) write(out, i + 2, g1 * gain)
            }
            i += stride
        }
        peak = blockPeak
        return out
    }
}
private fun read(a: ByteArray, i: Int): Float = ((a[i].toInt() and 255) or (a[i+1].toInt() shl 8)).toShort().toFloat()
private fun write(a: ByteArray, i: Int, x: Float) { val n = x.roundToInt().coerceIn(-32768,32767); a[i]=n.toByte();a[i+1]=(n shr 8).toByte() }
