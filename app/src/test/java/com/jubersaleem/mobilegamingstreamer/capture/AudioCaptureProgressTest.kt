package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioCaptureProgressTest {
    @Test fun missingOneLegInvalidatesCombinedProgressEvenIfAacKeepsEncodingSilence() {
        val source = AudioCaptureProgress(true)
        assertEquals(AudioCaptureProgress.State.UNKNOWN, source.sample(0, 48000, 2, true))
        for (t in 2000L..6000 step 2000) {
            source.microphone(384000); source.game(384000)
            assertEquals(if (t < 6000) AudioCaptureProgress.State.OBSERVING else AudioCaptureProgress.State.LOCAL_PROGRESS,
                source.sample(t, 48000, 2, true))
        }
        source.microphone(384000)
        val stalled = source.sample(8000, 48000, 2, true)
        assertEquals(AudioCaptureProgress.State.STALLED, stalled)
        assertEquals(AudioEncodedProgress.State.STALLED, combinedLocalAudio(stalled, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertEquals(AudioEncodedProgress.State.UNKNOWN, combinedLocalAudio(null, AudioEncodedProgress.State.LOCAL_PROGRESS))
        source.reset()
        assertEquals(AudioCaptureProgress.State.UNKNOWN, source.sample(10000, 48000, 2, true))
    }

    @Test fun inputAndAacProgressTogetherGateTheRealCoordinatorLearningWindow() {
        val capture = AudioCaptureProgress(true)
        val encoded = AudioEncodedProgress()
        val collector = AdaptiveWorkloadLearning.Collector(setOf("a"))
        var learned: AdaptiveWorkloadLearning.Observation? = null
        val run = AsiCoordinator().nextSession(workloadObserver = { sample ->
            learned = collector.observe(sample) ?: learned
        })
        encoded.record(80, 0)
        var frames = 1L
        for (t in 0L..650_000L step 2000) {
            if (t > 0) {
                capture.microphone(384000)
                // Deliberately stall the game leg halfway through otherwise healthy AAC.
                if (t != 12000L) capture.game(384000)
                val target = t * 48000 / 1024000
                while (frames < target) { encoded.record(80, frames * 1024000000L / 48000); frames++ }
            }
            run.observeMemory(t, false)
            run.evaluateThermal(t, 0, t, .2f, t)
            run.observeIndependentTransport("a", t, true, false, true)
            val audio = combinedLocalAudio(capture.sample(t, 48000, 2, true), encoded.sample(t, 48000).state)
            val evaluation = run.evaluateWorkload(t, listOf(AsiCoordinator.WorkloadSample("a", 60, 100, false,
                localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)), true, audio)
            run.executeWorkload(evaluation, { t }) { }
            if (t < 618000) assertNull(learned)
        }
        assertEquals(AdaptiveWorkloadLearning.Observation.LOCAL_WINDOW, learned)
        run.retire()
    }
}
