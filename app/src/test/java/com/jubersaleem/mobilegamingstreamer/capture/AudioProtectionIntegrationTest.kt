package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioProtectionIntegrationTest {
    @Test fun stalledAudioCapsOnlyPreviewAndHoldsIncreasesUntilFreshProgress() {
        val coordinator = AsiCoordinator().nextSession()
        var appliedFps = 60
        fun tick(t: Long, audio: AudioEncodedProgress.State): AsiCoordinator.Plan {
            coordinator.observeMemory(t, false)
            coordinator.evaluateThermal(t, 0, t, .2f, t)
            coordinator.observeIndependentTransport("one", t, true, false, true)
            val evaluation = coordinator.evaluateWorkload(t, listOf(AsiCoordinator.WorkloadSample("one", 60, 1920L*1080*60,
                false, appliedFps = appliedFps, localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)), true, audio)
            coordinator.executeWorkload(evaluation, { t }) { appliedFps = it.plan.groups.getValue("one").commandedFps }
            return coordinator.evaluateThermal(t, 0, t, .2f, t).plan
        }
        tick(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        for (t in 2000L..6000 step 2000) assertFalse(tick(t, AudioEncodedProgress.State.STALLED).audioProtectionLimited)
        val protected = tick(8000, AudioEncodedProgress.State.STALLED)
        assertTrue(protected.audioProtectionLimited)
        assertEquals(30, protected.previewFps)
        assertEquals(60, appliedFps) // no speculative video quality cut
        val increase = coordinator.requestManualBitrates(8000,
            listOf(AsiCoordinator.ManualBitrateRequest("one", 6_000_000, 5_000_000, false)))
        assertEquals(null, increase.manualBitrates["one"]?.commandedBps)
        val decrease = coordinator.requestManualBitrates(8000,
            listOf(AsiCoordinator.ManualBitrateRequest("one", 4_000_000, 5_000_000, false)))
        assertEquals(4_000_000, decrease.manualBitrates["one"]?.commandedBps)
        assertTrue(tick(10000, AudioEncodedProgress.State.UNKNOWN).audioProtectionLimited)
        for (t in 12000L..40000 step 2000) assertTrue(tick(t, AudioEncodedProgress.State.LOCAL_PROGRESS).audioProtectionLimited)
        val recovered = tick(42000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertFalse(recovered.audioProtectionLimited)
        assertEquals(45, recovered.previewFps) // gradual restoration
        coordinator.retire()
        assertFalse(coordinator.evaluateWorkload(44000, emptyList(), true, AudioEncodedProgress.State.LOCAL_PROGRESS).accepted)
    }

    @Test fun audioInterruptionBeforeSetterRejectsAnAlreadyApprovedIncrease() {
        val c = AsiCoordinator().nextSession()
        fun tick(t: Long, audio: AudioEncodedProgress.State) {
            c.observeMemory(t, false); c.evaluateThermal(t, 0, t, .2f, t)
            c.observeIndependentTransport("one", t, true, false, true)
            val e = c.evaluateWorkload(t, listOf(AsiCoordinator.WorkloadSample("one", 60, 100, false,
                localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)), true, audio)
            c.executeWorkload(e, { t }) { }
        }
        tick(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val request = c.requestManualBitrates(0, listOf(AsiCoordinator.ManualBitrateRequest("one", 6_000_000, 5_000_000, false)))
        val command = checkNotNull(request.manualBitrates["one"]?.commandId)
        for (t in 2000L..8000 step 2000) tick(t, AudioEncodedProgress.State.STALLED)
        var called = false
        assertFalse(c.executeBitrate(8000, "one", command, { 8000 }) { called = true; true })
        assertFalse(called)
    }

    @Test fun unknownOrGappedEvidenceCannotClearAnEstablishedLatch() {
        val policy = AudioProtectionPolicy()
        for (t in 0L..6000 step 2000) policy.observe(t, AudioEncodedProgress.State.STALLED)
        assertTrue(policy.limited)
        for (t in 8000L..34000 step 2000) policy.observe(t, AudioEncodedProgress.State.LOCAL_PROGRESS)
        policy.observe(40000, AudioEncodedProgress.State.LOCAL_PROGRESS) // gap resets continuous window
        for (t in 42000L..68000 step 2000) policy.observe(t, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(policy.limited)
        policy.observe(70000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertFalse(policy.limited)
    }
}
