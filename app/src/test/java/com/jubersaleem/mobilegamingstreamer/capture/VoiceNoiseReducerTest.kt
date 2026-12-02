package com.jubersaleem.mobilegamingstreamer.capture

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.*
import org.junit.Test

/** Synthetic PCM regressions, not a substitute for listening to real voices/fans/OEM routes. */
class VoiceNoiseReducerTest {
    private val rate = 48_000

    private fun tone(peak: Int, hz: Double, frames: Int, channels: Int = 1): ByteArray {
        val out = ByteArray(frames * channels * 2)
        repeat(frames) { frame ->
            val value = (sin(2.0 * PI * hz * frame / rate) * peak).toInt()
            repeat(channels) { channel ->
                val sample = if (channel == 0) value else value / 2
                val index = (frame * channels + channel) * 2
                out[index] = sample.toByte()
                out[index + 1] = (sample shr 8).toByte()
            }
        }
        return out
    }

    private fun rms(data: ByteArray, channels: Int = 1, channel: Int = 0): Double {
        var power = 0.0
        var count = 0
        var i = channel * 2
        while (i + 1 < data.size) {
            val value = ((data[i].toInt() and 255) or (data[i + 1].toInt() shl 8)).toShort().toDouble()
            power += value * value
            count++
            i += channels * 2
        }
        return sqrt(power / count.coerceAtLeast(1))
    }

    private fun trainFan(reducer: VoiceNoiseReducer): ByteArray {
        val input = tone(400, 250.0, 960)
        var output = input
        repeat(300) { output = reducer.process(input) }
        return output
    }

    @Test fun stationaryLowLevelFanIsAttenuatedAfterObservation() {
        val reducer = VoiceNoiseReducer(rate, 1)
        val ratio = rms(trainFan(reducer)) / rms(tone(400, 250.0, 960))
        assertTrue("synthetic stationary ratio=$ratio", ratio < 0.35)
    }

    @Test fun acousticSpeakerProfileDoesNotAggressivelyGateQuietVoices() {
        val reducer = VoiceNoiseReducer(rate, 1, preserveSpeakerPlayback = true)
        val ratio = rms(trainFan(reducer)) / rms(tone(400, 250.0, 960))
        assertTrue("bounded compatible profile ratio=$ratio", ratio in 0.48..1.02)
    }

    @Test fun louderVoiceBandOnsetOpensAfterFanWithoutRemainingClosed() {
        val reducer = VoiceNoiseReducer(rate, 1)
        trainFan(reducer)
        val voice = tone(6000, 800.0, 960)
        reducer.process(voice) // one detector window plus opening ramp
        val output = reducer.process(voice)
        assertTrue(reducer.speechLikely)
        assertTrue(rms(output) / rms(voice) > 0.85)
    }

    @Test fun speakingImmediatelyIsNotCalibrationMuted() {
        val voice = tone(6000, 800.0, 960)
        val output = VoiceNoiseReducer(rate, 1).process(voice)
        assertTrue(rms(output) / rms(voice) > 0.9)
    }

    @Test fun stereoGainIsLinkedAndChannelBalanceSurvives() {
        val reducer = VoiceNoiseReducer(rate, 2)
        val input = tone(6000, 800.0, 960, channels = 2)
        val output = reducer.process(input)
        assertEquals(input.size, output.size)
        assertEquals(2.0, rms(output, 2, 0) / rms(output, 2, 1), 0.02)
    }

    @Test fun arbitraryAlignedChunkBoundariesDoNotResetDetectorOrFilter() {
        val input = tone(400, 250.0, 48_000)
        val expected = VoiceNoiseReducer(rate, 1).process(input)
        val streaming = VoiceNoiseReducer(rate, 1)
        val actual = ByteArray(input.size)
        var offset = 0
        while (offset < input.size) {
            val size = minOf(274, input.size - offset)
            val result = streaming.process(input, offset, size)
            result.copyInto(actual, offset)
            offset += size
        }
        assertArrayEquals(expected, actual)
    }

    @Test fun highHissIsReducedWithoutTelephoneBandingSpeech() {
        val voice = tone(6000, 800.0, 9600)
        val hiss = tone(6000, 12_000.0, 9600)
        val voiceRatio = rms(VoiceNoiseReducer(rate, 1).process(voice)) / rms(voice)
        val hissRatio = rms(VoiceNoiseReducer(rate, 1).process(hiss)) / rms(hiss)
        assertTrue(voiceRatio > 0.9)
        assertTrue(hissRatio < voiceRatio * 0.8)
    }

    @Test fun silenceAndOffsetsAreSafe() {
        assertArrayEquals(ByteArray(960), VoiceNoiseReducer(rate, 1).process(ByteArray(960)))
        val input = tone(6000, 800.0, 960)
        val padded = byteArrayOf(11, 22) + input + byteArrayOf(33, 44)
        assertArrayEquals(VoiceNoiseReducer(rate, 1).process(input),
            VoiceNoiseReducer(rate, 1).process(padded, 2, input.size))
        assertEquals(0, VoiceNoiseReducer(rate, 1).process(ByteArray(0)).size)
    }

    @Test fun noiseOnlyCannotKeepPreviouslyBoostedAutoGain() {
        val gain = VoiceAutoGain(rate, 1)
        val quiet = tone(1163, 1000.0, rate)
        repeat(4) { gain.process(quiet) }
        val noise = tone(400, 250.0, rate)
        var output = noise
        repeat(3) { output = gain.process(noise, allowBoost = false) }
        assertTrue(rms(output) / rms(noise) < 1.1)
    }

    @Test fun incompleteStereoFrameIsNotMisinterpretedAsNextChannel() {
        assertEquals(4, MicrophoneHighPass(rate, 2).process(ByteArray(6)).size)
    }

    @Test fun nonFiniteMixerGainDoesNotCrashCapture() {
        val input = tone(4000, 800.0, 960)
        assertArrayEquals(Pcm16AudioMixer.mix(input, null),
            Pcm16AudioMixer.mix(input, null, Float.NaN, Float.POSITIVE_INFINITY))
    }
}
