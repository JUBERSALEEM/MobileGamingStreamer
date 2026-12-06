package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class LocalWorkloadQualificationTest {
    private val group = LocalWorkloadQualification.Group("a", 1920L * 1080 * 60, 60, 60, 1, 0,
        RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED, 1920, 1080, false)
    private fun LocalWorkloadQualification.tick(now: Long, groups: List<LocalWorkloadQualification.Group> = listOf(group),
        capture: Boolean? = true, memory: Boolean = true, thermal: AsiCoordinator.Risk = AsiCoordinator.Risk.CLEAR,
        network: AsiCoordinator.Risk = AsiCoordinator.Risk.CLEAR) = sample(now, groups, capture, memory, thermal, network, AudioEncodedProgress.State.LOCAL_PROGRESS)

    @Test fun representativeWindowIsSessionLocalAndResetByContextAndPressure() {
        val q = LocalWorkloadQualification()
        for (t in 0L..120_000L step 2_000) q.tick(t)
        assertEquals(LocalWorkloadQualification.State.LOCAL_WINDOW, q.current().state)
        assertEquals(LocalWorkloadQualification.State.OBSERVING, q.tick(122_000, listOf(group.copy(sceneRevision = 2))).state)
        for (t in 124_000L..244_000L step 2_000) q.tick(t, listOf(group.copy(sceneRevision = 2)))
        assertEquals(LocalWorkloadQualification.State.LOCAL_WINDOW, q.current().state)
        assertEquals(LocalWorkloadQualification.State.PRESSURED, q.tick(246_000, thermal = AsiCoordinator.Risk.CAUTION).state)
        assertEquals(0L, q.tick(248_000).observedMs)
        q.reset()
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.current().state)
    }
    @Test fun reducedAppliedRateCannotQualifyTheRequestedProfile() {
        val q = LocalWorkloadQualification()
        for (t in 0L..180_000L step 2_000) q.tick(t, listOf(group.copy(appliedFps = 30)))
        assertEquals(LocalWorkloadQualification.State.OBSERVING, q.current().state)
        assertEquals(0L, q.current().observedMs)
        assertEquals(emptyList<LocalWorkloadQualification.Envelope>(), q.current().envelope)
        assertEquals(0L, q.tick(182_000).observedMs)
    }
    @Test fun captureAndPreviewChangesRetireTheLocalEnvelope() {
        val q = LocalWorkloadQualification()
        for (t in 0L..120_000L step 2_000) q.tick(t)
        assertEquals(1920, q.current().envelope.single().captureWidth)
        assertEquals(0L, q.tick(122_000, listOf(group.copy(captureWidth = 1080, captureHeight = 1920))).observedMs)
        assertEquals(emptyList<LocalWorkloadQualification.Envelope>(), q.current().envelope)
        assertEquals(0L, q.tick(124_000, listOf(group.copy(previewAttached = true))).observedMs)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.tick(126_000, listOf(group.copy(previewAttached = null))).state)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.tick(128_000, listOf(group.copy(captureWidth = 0))).state)
    }
    @Test fun sparseIntermediateOrMissingInputsCannotQualify() {
        val q = LocalWorkloadQualification()
        assertEquals(LocalWorkloadQualification.State.INCONCLUSIVE, q.tick(1, listOf(group.copy(evidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS))).state)
        assertEquals(LocalWorkloadQualification.State.OBSERVING, q.tick(2, listOf(group.copy(evidence = RuntimeWorkloadEvidence.State.UNKNOWN))).state)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.tick(3, network = AsiCoordinator.Risk.UNKNOWN).state)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.tick(4, capture = null).state)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.tick(5, memory = false).state)
    }
    @Test fun changedRatesGroupsAndGapsInvalidateObservation() {
        val q = LocalWorkloadQualification()
        q.tick(1); q.tick(2001)
        assertEquals(0L, q.tick(4001, listOf(group.copy(appliedFps = 30))).observedMs)
        assertEquals(0L, q.tick(6001, listOf(group.copy(bitrateCommand = 1))).observedMs)
        assertEquals(0L, q.tick(8001, listOf(group, group.copy(id = "b"))).observedMs)
        assertEquals(0L, q.tick(15000, listOf(group, group.copy(id = "b"))).observedMs)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, q.tick(14999).state)
    }
}

class LocalQualificationCoordinatorIntegrationTest {
    @Test fun coordinatorPublishesInvalidatesAndCannotLeakAcrossSessions() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("one", 60, 1920L * 1080 * 60, false,
            localEvidence = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
            captureWidth = 1920, captureHeight = 1080, previewAttached = false)
        for (time in 0L..130_000L step 2_000) {
            asi.observeMemory(time, false)
            asi.updateThermal(time, AsiCoordinator.ThermalInput(0, time, .3f, time, 60))
            asi.observeIndependentTransport("one", time, true, false, true)
            val evaluated = asi.evaluateWorkload(time, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.executeWorkload(evaluated, { time }) { }
        }
        assertEquals(LocalWorkloadQualification.State.LOCAL_WINDOW, asi.snapshot().localWorkload.state)
        asi.observeIndependentTransport("one", 132_000, true, true, true)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, asi.snapshot().localWorkload.state)
        assertEquals(LocalWorkloadQualification.State.UNKNOWN, AsiCoordinator().snapshot().localWorkload.state)
        asi.retire()
        assertEquals(false, asi.evaluateWorkload(134_000, listOf(sample), true).accepted)
    }
    @Test fun sharedIntermediateNeverBecomesSustained() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("shared", 30, 1280L * 720 * 30, false,
            sharesNetworkEncoder = true, hasMailbox = false, localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS,
            captureWidth = 1280, captureHeight = 720, previewAttached = false)
        for (time in 0L..140_000L step 2_000) {
            asi.observeMemory(time, false)
            asi.updateThermal(time, AsiCoordinator.ThermalInput(0, time, .3f, time, 30))
            asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "local", false, healthy = true))
            val result = asi.evaluateWorkload(time, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.executeWorkload(result, { time }) { }
        }
        assertEquals(LocalWorkloadQualification.State.INCONCLUSIVE, asi.snapshot().localWorkload.state)
    }
}

class LocalQualificationPresentationTest {
    @Test fun localEvidenceAndFreshCadenceAreNotPresentedAsDeviceOrReceiverProof() {
        val asi = AsiCoordinator()
        val reading = EncoderCadenceTracker.Observation(1000, 2000, 90, 45.0)
        val plan = asi.updateGroups(1000, listOf(AsiCoordinator.GroupInput("one", 60, 60, 2,
            false, encodedCadence = reading)), true).copy(localWorkload = LocalWorkloadQualification.Result(
                LocalWorkloadQualification.State.LOCAL_WINDOW, 1000, 120_000, 1))
        val view = AsiControlModel.render(AsiControlFeed.Snapshot(plan), 1000, true)
        val local = view.workload.first { it.label == "Local workload assessment" }.value
        org.junit.Assert.assertTrue(local.contains("not device capacity or receiver proof"))
        org.junit.Assert.assertTrue(view.workload.any { it.label.startsWith("Codec cadence") && it.value.contains("not unique capture frames") })
        val stale = AsiControlModel.render(AsiControlFeed.Snapshot(plan), 7000, true)
        assertEquals("Unknown or stale", stale.workload.first { it.label == "Local workload assessment" }.value)
        org.junit.Assert.assertFalse(stale.workload.any { it.label.startsWith("Codec cadence") })
    }
}
