package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CombinedWorkloadActuationTest {
    @Test fun conflictingBitrateOutputHoldsRecoveryAndFreshConsistentOutputRequalifiesOnlyItsGroup() {
        val asi = AsiCoordinator()
        fun workload(now: Long) {
            asi.observeMemory(now, false); asi.evaluateThermal(now, 0, now, .2f, now)
            asi.observeIndependentTransport("a", now, true, false, true)
            asi.observeIndependentTransport("b", now, true, false, true)
            val samples = listOf("a", "b").map { AsiCoordinator.WorkloadSample(it, 30, 1000, false,
                localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED) }
            val plan = asi.evaluateWorkload(now, samples, true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(asi.executeWorkload(plan, { now }) {})
        }
        workload(0)
        val down = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false))).manualBitrates.getValue("a")
        assertTrue(asi.executeBitrate(1, "a", down.commandId!!) { true })
        fun window(start: Long, bytes: Long) = EncoderOutputEvidence.Window(start, start + 2000, 60, bytes)
        for (start in 2_002L..12_002L step 2_000) asi.observeEncodedOutput("a", window(start, 1_000_000))
        assertEquals(BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET, asi.snapshot().bitrateOutputEffects.getValue("a").state)
        assertEquals(AsiCoordinator.State.CAUTION, asi.snapshot().state)
        workload(14_002)
        val assessment = asi.snapshot().workloadAssessment
        assertEquals(WorkloadAssessment.State.UNKNOWN, assessment.groups.getValue("a"))
        assertEquals(WorkloadAssessment.State.LOCAL_PROGRESS, assessment.groups.getValue("b"))
        assertFalse(asi.snapshot().recoveryEligible)
        val increaseA = AsiCoordinator.ManualBitrateRequest("a", 3_000_000, 2_000_000, false)
        val increaseB = AsiCoordinator.ManualBitrateRequest("b", 3_000_000, 2_000_000, false)
        val decisions = asi.requestManualBitrates(14_002, listOf(increaseA, increaseB)).manualBitrates
        assertNull(decisions.getValue("a").commandId)
        assertTrue(decisions.getValue("b").commandId != null)
        for (start in 14_002L..24_002L step 2_000) asi.observeEncodedOutput("a", window(start, 250_000))
        workload(26_002)
        assertEquals(BitrateOutputEffect.State.OUTPUT_CONSISTENT, asi.snapshot().bitrateOutputEffects.getValue("a").state)
        assertEquals(WorkloadAssessment.State.LOCAL_PROGRESS, asi.snapshot().workloadAssessment.groups.getValue("a"))
        assertTrue(asi.requestManualBitrates(26_002, listOf(increaseA)).manualBitrates.getValue("a").commandId != null)
        assertFalse(asi.snapshot().bitrateOutputEffects.getValue("a").state == BitrateOutputEffect.State.AWAITING_OUTPUT)
        // Local consistency alone is never asserted to be codec readback or receiver proof.
        assertTrue(AsiControlModel.render(AsiControlFeed.Snapshot(asi.snapshot()), 26_002, true)
            .commands.any { it.value.contains("causality, codec target and receiver remain unverified") })
    }

    @Test fun retiredGroupsContradictoryOutputDoesNotPoisonTheRemainingGroup() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val a = AsiCoordinator.WorkloadSample("a", 30, 1000, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
        asi.evaluateWorkload(0, listOf(a), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val id = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false)))
            .manualBitrates.getValue("a").commandId!!
        assertTrue(asi.executeBitrate(1, "a", id) { true })
        for (start in 2_002L..12_002L step 2_000) asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(start, start + 2000, 60, 1_000_000))
        assertEquals(AsiCoordinator.State.CAUTION, asi.snapshot().state)
        val now = 14_002L
        asi.observeMemory(now, false); asi.evaluateThermal(now, 0, now, .2f, now)
        asi.observeIndependentTransport("b", now, true, false, true)
        val remaining = asi.evaluateWorkload(now, listOf(a.copy(id = "b")), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(AsiCoordinator.State.STABLE, remaining.plan.state)
        assertTrue(remaining.plan.recoveryEligible)
    }

    @Test fun uncertainTargetOfRetiredGroupDoesNotBlockAHealthySibling() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val a = AsiCoordinator.WorkloadSample("a", 30, 1000, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
        asi.evaluateWorkload(0, listOf(a), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val id = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("a", 2_000_000, 4_000_000, false)))
            .manualBitrates.getValue("a").commandId!!
        assertFalse(asi.executeBitrate(1, "a", id) { false })
        assertTrue(asi.isBitrateTargetUncertain("a"))
        asi.observeIndependentTransport("b", 2, true, false, true)
        val remaining = asi.evaluateWorkload(2, listOf(a.copy(id = "b")), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(AsiCoordinator.State.STABLE, remaining.plan.state)
        assertTrue(remaining.plan.recoveryEligible)
        assertTrue(asi.isBitrateTargetUncertain("a")) // still held if that group returns
    }

    @Test fun sharedAssessedBackpressureCannotTeachAFalseGoodStartupWindow() {
        val collector = AdaptiveWorkloadLearning.Collector(setOf("shared"))
        val results = mutableListOf<AdaptiveWorkloadLearning.Observation>()
        val asi = AsiCoordinator().nextSession(workloadObserver = { collector.observe(it)?.let(results::add) })
        for (time in 0L..130_000L step 2000) {
            asi.observeMemory(time, false); asi.evaluateThermal(time, 0, time, .2f, time)
            asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "local progress", healthy = true))
            val group = AsiCoordinator.WorkloadSample("shared", 30, 1000, true, sharesNetworkEncoder = true,
                hasMailbox = false, localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
                captureWidth = 1920, captureHeight = 1080, previewAttached = false)
            val plan = asi.evaluateWorkload(time, listOf(group), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertEquals(WorkloadAssessment.State.PRESSURED, plan.plan.workloadAssessment.state)
            assertEquals(LocalWorkloadQualification.State.OBSERVING, plan.plan.localWorkload.state)
        }
        // A raw pressure flag alone is not the six-second measured failure
        // needed to teach a negative record either.
        assertTrue(results.isEmpty())
    }

    @Test fun currentTopologyMissingAudioAndOldWindowsCannotBecomeCombinedSuccess() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("old", 0, true, false, true)
        val old = AsiCoordinator.WorkloadSample("old", 30, 1000, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
        asi.evaluateWorkload(0, listOf(old), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val replacement = old.copy(id = "new")
        val unknown = asi.evaluateWorkload(1, listOf(replacement), true, AudioEncodedProgress.State.UNKNOWN)
        assertEquals(WorkloadAssessment.State.UNKNOWN, unknown.plan.workloadAssessment.state)
        assertEquals(WorkloadAssessment.State.UNKNOWN, unknown.plan.workloadAssessment.groups.getValue("new"))
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, unknown.plan.localWorkload.state)
        asi.observeIndependentTransport("new", 2, true, false, true)
        val conflict = asi.evaluateWorkload(2, listOf(replacement.copy(backpressured = true)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(WorkloadAssessment.State.PRESSURED, conflict.plan.workloadAssessment.state)
    }
}

class BitrateOutputEffectTest {
    @Test fun sparseCodecOutputCannotUnlockRecoveryEvenOverAFullWindow() {
        val effect = BitrateOutputEffect()
        effect.applied("a", 1, 2_000_000, 0)
        for (start in 1_000L..11_000L step 2_000) effect.observe("a", EncoderOutputEvidence.Window(start, start + 2_000, 1, 1_000))
        assertEquals(BitrateOutputEffect.State.INCONCLUSIVE, effect.snapshot().getValue("a").state)
        assertFalse(effect.clearForRecovery("a", 13_000))
    }

    @Test fun requiresContinuousRecentPostCommandOutputAndRejectsOverlapOrGaps() {
        val effect = BitrateOutputEffect()
        effect.applied("a", 1, 2_000_000, 1_000)
        effect.observe("a", EncoderOutputEvidence.Window(0, 2000, 60, 500_000))
        assertEquals(BitrateOutputEffect.State.AWAITING_OUTPUT, effect.snapshot().getValue("a").state)
        for (start in 2000L..12_000L step 2000) effect.observe("a", EncoderOutputEvidence.Window(start, start + 2000, 60, 250_000))
        assertEquals(BitrateOutputEffect.State.OUTPUT_CONSISTENT, effect.snapshot().getValue("a").state)
        assertTrue(effect.clearForRecovery("a", 14_000))
        assertFalse(effect.clearForRecovery("a", 19_001))
        effect.observe("a", EncoderOutputEvidence.Window(13_000, 15_000, 60, 500_000))
        assertEquals(14_000L, effect.snapshot().getValue("a").endMs)
        effect.observe("a", EncoderOutputEvidence.Window(16_000, 18_000, 0, 0))
        assertEquals(BitrateOutputEffect.State.INCONCLUSIVE, effect.snapshot().getValue("a").state)
        assertFalse(effect.clearForRecovery("a", 18_000))
    }
}
