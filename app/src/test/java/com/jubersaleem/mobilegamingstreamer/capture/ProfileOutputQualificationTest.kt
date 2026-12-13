package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileOutputQualificationTest {
    @Test fun missingStaleWrongTargetOrContradictoryOutputNeverQualifies() {
        val good = BitrateOutputEffect.Evidence(1, 2_000_000, 1_000,
            BitrateOutputEffect.State.OUTPUT_CONSISTENT, 14_000, 12_000, 360, 2_000_000, encoderGeneration = 1L)
        fun test(e: BitrateOutputEffect.Evidence?) =
            ProfileOutputQualification.isConsistent(15_000, 1_000, 2_000_000, 1L, true, true, e)
        assertTrue(test(good))
        assertFalse(test(null))
        assertFalse(test(good.copy(targetBps = 3_000_000)))
        assertFalse(test(good.copy(encoderGeneration = 2L)))
        assertFalse(test(good.copy(submittedAtMs = 999)))
        assertFalse(test(good.copy(state = BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET)))
        assertFalse(test(good.copy(endMs = 9_999)))
        assertFalse(ProfileOutputQualification.isConsistent(15_000, 1_000, 2_000_000, 1L, false, true, good))
        assertFalse(ProfileOutputQualification.isConsistent(15_000, 1_000, 2_000_000, 1L, true, false, good))
    }
    @Test fun staleContradictionDoesNotRollbackAnotherTransaction() {
        val bad = BitrateOutputEffect.Evidence(1, 2_000_000, 1_000,
            BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET, 14_000, 12_000, 360, 5_000_000, encoderGeneration = 1L)
        assertTrue(ProfileOutputQualification.isContradicted(15_000, 1_000, 2_000_000, 1L, bad))
        assertFalse(ProfileOutputQualification.isContradicted(15_000, 1_001, 2_000_000, 1L, bad))
        assertFalse(ProfileOutputQualification.isContradicted(15_000, 1_000, 3_000_000, 1L, bad))
        assertFalse(ProfileOutputQualification.isContradicted(20_000, 1_000, 2_000_000, 1L, bad))
    }

    @Test fun profileNeedsFreshMatchingSustainedFrameCadence() {
        val good = FpsOutputEffect.Evidence(7, 30, 1_000,
            FpsOutputEffect.State.OUTPUT_WITHIN_BAND, 8_000, 6_000, 180, encoderGeneration = 1L)
        fun check(e: FpsOutputEffect.Evidence?) =
            ProfileOutputQualification.fpsConsistent(9_000, 1_000, 30, 1L, e)
        assertTrue(check(good))
        assertFalse(check(null))
        assertFalse(check(good.copy(targetFps = 60)))
        assertFalse(check(good.copy(encoderGeneration = 2L)))
        assertFalse(check(good.copy(appliedAtMs = 999)))
        assertFalse(check(good.copy(outputAtMs = 3_999)))
        assertFalse(check(good.copy(state = FpsOutputEffect.State.INCONCLUSIVE)))
        val above = good.copy(state = FpsOutputEffect.State.OUTPUT_ABOVE_BAND)
        assertFalse(check(above))
        assertTrue(ProfileOutputQualification.fpsContradicted(9_000, 1_000, 30, 1L, above))
        assertFalse(ProfileOutputQualification.fpsContradicted(9_000, 1_001, 30, 1L, above))
    }

    @Test fun realCadenceObserverMustCollectSixSecondsAfterSwitch() {
        val tracker = FpsOutputEffect()
        tracker.applied("a", 1, 30, 1_000, 1L)
        for (i in 0 until 6) {
            val end = 2_500L + i * 1_000L
            tracker.observe("a", end, EncoderCadenceTracker.Observation(end, 1_000, 30, 30.0, 1L))
            val qualified = ProfileOutputQualification.fpsConsistent(end, 1_000, 30, 1L, tracker.snapshot()["a"])
            if (i < 5) assertFalse(qualified) else assertTrue(qualified)
        }
        tracker.applied("a", 2, 60, 9_000, 2L)
        assertFalse(ProfileOutputQualification.fpsConsistent(9_000, 9_000, 60, 2L, tracker.snapshot()["a"]))
    }

    @Test fun wrongGenerationWindowsCannotAccumulateIntoNewCodecEvidence() {
        val bitrate = BitrateOutputEffect()
        val fps = FpsOutputEffect()
        bitrate.applied("a", 1, 2_000_000, 1_000, 2L)
        fps.applied("a", 1, 30, 1_000, 2L)
        for (i in 0 until 12) {
            val start = 1_500L + i * 1_000L
            bitrate.observe("a", EncoderOutputEvidence.Window(start, start + 1_000, 30, 250_000, 1L))
            fps.observe("a", start + 1_000, EncoderCadenceTracker.Observation(start + 1_000, 1_000, 30, 30.0, 1L))
        }
        assertFalse(ProfileOutputQualification.isConsistent(14_000, 1_000, 2_000_000, 2L,
            true, true, bitrate.snapshot()["a"]))
        assertFalse(ProfileOutputQualification.fpsConsistent(14_000, 1_000, 30, 2L, fps.snapshot()["a"]))
    }

    @Test fun counterWindowRebaselinesOnEncoderReplacement() {
        val tracker = EncoderOutputEvidence()
        val first = EncoderOutputCounter.Snapshot(100, 100_000)
        tracker.sample(1_000, first, 1L)
        assertTrue(tracker.sample(2_000, EncoderOutputCounter.Snapshot(130, 350_000), 1L) != null)
        assertTrue(tracker.sample(3_000, EncoderOutputCounter.Snapshot(150, 500_000), 2L) == null)
        assertTrue(tracker.sample(3_500, EncoderOutputCounter.Snapshot(175, 700_000), 1L) == null)
        val next = tracker.sample(4_000, EncoderOutputCounter.Snapshot(180, 750_000), 2L)
        assertTrue(next != null && next.encoderGeneration == 2L && next.frames == 30L)
    }

}
