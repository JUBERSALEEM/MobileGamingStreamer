package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTimestampEvidenceTest {
    @Test fun detectsLocalRegressionAndRequiresNewContinuousWindows() {
        val counter = EncoderOutputCounter()
        val tracker = VideoTimestampEvidence()
        counter.record(50, 1_000)
        assertEquals(VideoTimestampEvidence.State.UNKNOWN, tracker.sample(0, counter.snapshot()).state)
        for (t in 2L..6L step 2) {
            counter.record(50, 1_000 + t * 1_000_000)
            val result = tracker.sample(t * 1000, counter.snapshot())
            assertEquals(if (t == 6L) VideoTimestampEvidence.State.LOCAL_PROGRESS else VideoTimestampEvidence.State.OBSERVING, result.state)
        }
        counter.record(50, 1)
        assertEquals(VideoTimestampEvidence.State.NON_MONOTONIC, tracker.sample(8_000, counter.snapshot()).state)
        for (t in 10L..14L step 2) {
            counter.record(50, t * 1_000_000)
            assertEquals(if (t == 14L) VideoTimestampEvidence.State.LOCAL_PROGRESS else VideoTimestampEvidence.State.OBSERVING,
                tracker.sample(t * 1000, counter.snapshot()).state)
        }
        assertEquals(VideoTimestampEvidence.State.UNKNOWN, tracker.sample(14_000, counter.snapshot()).state)
    }
    @Test fun missingTimestampsGapAndCounterResetCannotAuthorizeRecovery() {
        val counter = EncoderOutputCounter()
        val tracker = VideoTimestampEvidence()
        counter.record(100, 10)
        tracker.sample(0, counter.snapshot())
        counter.record(100)
        assertFalse(tracker.sample(2_000, counter.snapshot()).recoveryClear)
        counter.record(100, 20)
        assertEquals(VideoTimestampEvidence.State.UNKNOWN, tracker.sample(10_000, counter.snapshot()).state)
        assertEquals(VideoTimestampEvidence.State.UNKNOWN, tracker.sample(12_000, EncoderOutputCounter().snapshot()).state)
    }
    @Test fun coordinatorHoldsPreviouslyApprovedIncreaseWhenTimestampEvidenceTurnsUncertain() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        asi.updateGroups(0, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val request = AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false)
        val command = asi.requestManualBitrates(1, listOf(request)).manualBitrates.getValue("a").commandId!!
        val sample = AsiCoordinator.WorkloadSample("a", 30, 100, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
            videoTimestamp = VideoTimestampEvidence.Result(2, VideoTimestampEvidence.State.NON_MONOTONIC))
        val result = asi.evaluateWorkload(2, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertFalse(result.plan.recoveryEligible)
        var called = false
        assertFalse(asi.executeBitrate(2, "a", command) { called = true; true })
        assertFalse(called)
        assertEquals(WorkloadAssessment.State.UNKNOWN, result.plan.workloadAssessment.groups["a"])
        val view = AsiControlModel.render(AsiControlFeed.Snapshot(result.plan), 2, true)
        assertTrue(view.workload.any { it.label == "Video timestamps · a" && it.value.contains("reordering") && it.value.contains("not audio/video sync") })
        val stale = AsiControlModel.render(AsiControlFeed.Snapshot(result.plan), 5_003, true)
        assertTrue(stale.workload.any { it.label == "Video timestamps · a" && it.value.contains("Unknown or stale") })
    }
    @Test fun timestampUncertaintyIsIsolatedToAffectedIndependentEncoder() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        asi.observeIndependentTransport("b", 0, true, false, true)
        val sample = AsiCoordinator.WorkloadSample("a", 30, 100, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
            videoTimestamp = VideoTimestampEvidence.Result(1, VideoTimestampEvidence.State.NON_MONOTONIC))
        val good = sample.copy(id = "b", videoTimestamp = VideoTimestampEvidence.Result(1, VideoTimestampEvidence.State.LOCAL_PROGRESS))
        asi.evaluateWorkload(1, listOf(sample, good), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val decisions = asi.requestManualBitrates(1, listOf(
            AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false),
            AsiCoordinator.ManualBitrateRequest("b", 6_000_000, 4_000_000, false)))
        assertEquals(null, decisions.manualBitrates.getValue("a").commandId)
        val command = decisions.manualBitrates.getValue("b").commandId!!
        var target = 0
        assertTrue(asi.executeBitrate(1, "b", command) { target = it; true })
        assertEquals(6_000_000, target)
    }
    @Test fun timestampFreshnessIsRecheckedAtProposalAndSetterEvenWhenOtherInputsAreFresh() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.evaluateThermal(0, 0, 0, .2f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val sample = AsiCoordinator.WorkloadSample("a", 30, 100, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
            videoTimestamp = VideoTimestampEvidence.Result(1, VideoTimestampEvidence.State.LOCAL_PROGRESS))
        asi.evaluateWorkload(1, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        val request = AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false)
        val command = asi.requestManualBitrates(1, listOf(request)).manualBitrates.getValue("a").commandId!!
        asi.observeAudio(5_002, AudioEncodedProgress.State.LOCAL_PROGRESS)
        var called = false
        assertFalse(asi.executeBitrate(5_002, "a", command) { called = true; true })
        assertFalse(called)
        assertEquals(null, asi.requestManualBitrates(5_002, listOf(request)).manualBitrates.getValue("a").commandId)
    }
}
