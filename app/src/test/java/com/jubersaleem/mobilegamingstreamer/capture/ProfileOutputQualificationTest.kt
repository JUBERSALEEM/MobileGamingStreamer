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

}
