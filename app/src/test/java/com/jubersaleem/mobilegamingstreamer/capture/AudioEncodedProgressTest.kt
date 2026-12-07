package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioEncodedProgressTest {
    @Test fun requiresContinuousAacProgressAndRecoversAfterStall() {
        for (rate in listOf(44100, 48000)) {
            val progress = AudioEncodedProgress()
            progress.record(100, 0)
            var frame = 1L
            fun advance(ms: Long) {
                val target = ms * rate / 1024000
                while (frame < target) { progress.record(100, frame * 1024000000L / rate); frame++ }
            }
            assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(0, rate).state)
            for (t in 2000L..6000 step 2000) {
                advance(t)
                val result = progress.sample(t, rate)
                assertEquals(if (t < 6000) AudioEncodedProgress.State.OBSERVING else AudioEncodedProgress.State.LOCAL_PROGRESS, result.state)
            }
            for (t in 8000L..140000 step 2000) {
                advance(t)
                assertEquals(AudioEncodedProgress.State.LOCAL_PROGRESS, progress.sample(t, rate).state)
            }
            assertEquals(AudioEncodedProgress.State.STALLED, progress.sample(142000, rate).state)
            for (t in 144000L..154000 step 2000) {
                // Do not burst the packets lost during the stall.
                frame = ((t - 2000) * rate / 1024000)
                advance(t)
                val expected = when { t == 144000L -> AudioEncodedProgress.State.UNKNOWN
                    t < 150000 -> AudioEncodedProgress.State.OBSERVING
                    else -> AudioEncodedProgress.State.LOCAL_PROGRESS }
                assertEquals(expected, progress.sample(t, rate).state)
            }
        }
    }
    @Test fun resettingObservationRequiresNewContinuousCodecProgress() {
        val progress = AudioEncodedProgress()
        var frame = 0L
        fun recordUntil(ms: Long) {
            while (frame < ms * 48000 / 1024000) {
                progress.record(100, frame * 1024000000L / 48000); frame++
            }
        }
        progress.sample(0, 48000)
        for (t in 2000L..8000 step 2000) { recordUntil(t); progress.sample(t, 48000) }
        progress.resetObservation()
        recordUntil(10000)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(10000, 48000).state)
        for (t in 12000L..16000 step 2000) {
            recordUntil(t)
            assertEquals(if (t < 16000) AudioEncodedProgress.State.OBSERVING else AudioEncodedProgress.State.LOCAL_PROGRESS,
                progress.sample(t, 48000).state)
        }
    }
    @Test fun regressionsSparseDataAndLongGapsNeverCountAsProgress() {
        val progress = AudioEncodedProgress()
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(0, 48000).state)
        progress.record(80, 5000); progress.record(80, 5000)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(2000, 48000).state)
        progress.record(80, 6000)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(4000, 48000).state)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(10000, 48000).state)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(10000, 48000).state)
        assertEquals(AudioEncodedProgress.State.UNKNOWN, progress.sample(12000, 0).state)
    }
}
