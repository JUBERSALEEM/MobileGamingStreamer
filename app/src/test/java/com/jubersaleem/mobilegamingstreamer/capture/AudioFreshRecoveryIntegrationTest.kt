package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFreshRecoveryIntegrationTest {
    @Test fun missingAndStaleAudioBlockManualIncreaseAtProposalAndAtExecutionButNotDownwardSafety() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val up = AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false)
        val down = up.copy(requestedBps = 2_000_000)
        assertNull(asi.requestManualBitrates(1, listOf(up)).manualBitrates.getValue("a").commandId)
        assertTrue(asi.requestManualBitrates(1, listOf(down)).manualBitrates.getValue("a").commandId != null)
        asi.observeAudio(2, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val approved = asi.requestManualBitrates(2, listOf(up)).manualBitrates.getValue("a").commandId!!
        var called = false
        assertFalse(asi.executeBitrate(5_003, "a", approved) { called = true; true })
        assertFalse(called)
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
        asi.observeAudio(5_003, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val fresh = asi.requestManualBitrates(5_003, listOf(up)).manualBitrates.getValue("a").commandId!!
        assertTrue(asi.executeBitrate(5_003, "a", fresh) { called = true; true })
        assertTrue(called)
        assertFalse(asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS))
        assertFalse(asi.observeAudio(5_003, AudioEncodedProgress.State.STALLED))
    }

    @Test fun independentPacingRecoveryNeedsFreshAudioAndItsOwnTransport() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        val low = AsiCoordinator.GroupInput("a", 60, 30, 1, false)
        val target = low.copy(proposedFps = 60, proposedSlots = 2)
        asi.updateGroups(0, listOf(low), true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        assertEquals(30, asi.updateGroups(1, listOf(target), true).groups.getValue("a").commandedFps)
        asi.observeAudio(2, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.observeIndependentTransport("a", 2, true, true, true)
        assertEquals(30, asi.updateGroups(2, listOf(target), true).groups.getValue("a").commandedFps)
        asi.observeIndependentTransport("a", 3, true, false, true)
        assertEquals(45, asi.updateGroups(3, listOf(target), true).groups.getValue("a").commandedFps)
    }

    @Test fun optionalPreviewRecoveryWaitsForAudioDuringAStreamButNotWhileIdle() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false)
        asi.updateThermal(0, AsiCoordinator.ThermalInput(4, 0, .95f, 0, 15))
        val sample = AsiCoordinator.WorkloadSample("a", 30, 1000, false)
        asi.evaluateWorkload(1, listOf(sample), true, AudioEncodedProgress.State.UNKNOWN)
        val held = asi.updateThermal(2, AsiCoordinator.ThermalInput(0, 2, .2f, 2, 60))
        assertEquals(15, held.previewFps)
        assertTrue(held.rejected.any { it.contains("audio") })
        asi.observeAudio(3, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(30, asi.updateThermal(3, AsiCoordinator.ThermalInput(0, 3, .2f, 3, 60)).previewFps)
        val idle = AsiCoordinator()
        idle.observeMemory(0, false)
        idle.updateThermal(0, AsiCoordinator.ThermalInput(4, 0, .95f, 0, 15))
        assertEquals(30, idle.updateThermal(1, AsiCoordinator.ThermalInput(0, 1, .2f, 1, 60)).previewFps)
    }

    @Test fun stalledOrMissingAudioCannotBeReportedAsStableOrQualified() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val sample = AsiCoordinator.WorkloadSample("a", 30, 1000, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED)
        val unknown = asi.evaluateWorkload(1, listOf(sample), true)
        assertFalse(unknown.plan.recoveryEligible)
        assertEquals(AsiCoordinator.State.INITIALIZING, unknown.plan.state)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, unknown.plan.localWorkload.state)
        val stalled = asi.evaluateWorkload(2, listOf(sample), true, AudioEncodedProgress.State.STALLED)
        assertEquals(WorkloadAssessment.State.PRESSURED, stalled.plan.workloadAssessment.state)
        assertFalse(stalled.plan.recoveryEligible)
    }
}
