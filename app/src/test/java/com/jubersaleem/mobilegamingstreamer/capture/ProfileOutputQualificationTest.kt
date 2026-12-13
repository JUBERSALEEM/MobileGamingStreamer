package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileOutputQualificationTest {
    @Test fun missingStaleWrongTargetOrContradictoryOutputNeverQualifies() {
        val good = BitrateOutputEffect.Evidence(1, 2_000_000, 1_000,
            BitrateOutputEffect.State.OUTPUT_CONSISTENT, 14_000, 12_000, 360, 2_000_000)
        fun test(e: BitrateOutputEffect.Evidence?) =
            ProfileOutputQualification.isConsistent(15_000, 1_000, 2_000_000, true, true, e)
        assertTrue(test(good))
        assertFalse(test(null))
        assertFalse(test(good.copy(targetBps = 3_000_000)))
        assertFalse(test(good.copy(submittedAtMs = 999)))
        assertFalse(test(good.copy(state = BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET)))
        assertFalse(test(good.copy(endMs = 9_999)))
        assertFalse(ProfileOutputQualification.isConsistent(15_000, 1_000, 2_000_000, false, true, good))
        assertFalse(ProfileOutputQualification.isConsistent(15_000, 1_000, 2_000_000, true, false, good))
    }
    @Test fun staleContradictionDoesNotRollbackAnotherTransaction() {
        val bad = BitrateOutputEffect.Evidence(1, 2_000_000, 1_000,
            BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET, 14_000, 12_000, 360, 5_000_000)
        assertTrue(ProfileOutputQualification.isContradicted(15_000, 1_000, 2_000_000, bad))
        assertFalse(ProfileOutputQualification.isContradicted(15_000, 1_001, 2_000_000, bad))
        assertFalse(ProfileOutputQualification.isContradicted(15_000, 1_000, 3_000_000, bad))
        assertFalse(ProfileOutputQualification.isContradicted(20_000, 1_000, 2_000_000, bad))
    }

    @Test fun profileNeedsFreshMatchingSustainedFrameCadence() {
        val good = FpsOutputEffect.Evidence(7, 30, 1_000,
            FpsOutputEffect.State.OUTPUT_WITHIN_BAND, 8_000, 6_000, 180)
        fun check(e: FpsOutputEffect.Evidence?) =
            ProfileOutputQualification.fpsConsistent(9_000, 1_000, 30, e)
        assertTrue(check(good))
        assertFalse(check(null))
        assertFalse(check(good.copy(targetFps = 60)))
        assertFalse(check(good.copy(appliedAtMs = 999)))
        assertFalse(check(good.copy(outputAtMs = 3_999)))
        assertFalse(check(good.copy(state = FpsOutputEffect.State.INCONCLUSIVE)))
        val above = good.copy(state = FpsOutputEffect.State.OUTPUT_ABOVE_BAND)
        assertFalse(check(above))
        assertTrue(ProfileOutputQualification.fpsContradicted(9_000, 1_000, 30, above))
        assertFalse(ProfileOutputQualification.fpsContradicted(9_000, 1_001, 30, above))
    }

    @Test fun realCadenceObserverMustCollectSixSecondsAfterSwitch() {
        val tracker = FpsOutputEffect()
        tracker.applied("a", 1, 30, 1_000)
        for (i in 0 until 6) {
            val end = 2_500L + i * 1_000L
            tracker.observe("a", end, EncoderCadenceTracker.Observation(end, 1_000, 30, 30.0))
            val qualified = ProfileOutputQualification.fpsConsistent(end, 1_000, 30, tracker.snapshot()["a"])
            if (i < 5) assertFalse(qualified) else assertTrue(qualified)
        }
        tracker.applied("a", 2, 60, 9_000)
        assertFalse(ProfileOutputQualification.fpsConsistent(9_000, 9_000, 60, tracker.snapshot()["a"]))
    }

}
