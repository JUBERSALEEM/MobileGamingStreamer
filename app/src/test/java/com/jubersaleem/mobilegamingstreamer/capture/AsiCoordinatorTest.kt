package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiCoordinatorTest {
    private fun thermal(now: Long, status: Int? = 0, headroom: Float? = .3f, preview: Int = 60) =
        AsiCoordinator.ThermalInput(status, now, headroom, now, preview)
    private fun group(id: String = "shared", proposed: Int = 60, slots: Int = 2,
        pressure: Boolean = false, shared: Boolean = true) =
        AsiCoordinator.GroupInput(id, 60, proposed, slots, pressure, shared)
    private fun network(action: AsiCoordinator.BitrateAction, proposed: Int? = null, valid: Boolean = true,
        pressure: Boolean = false) = AsiCoordinator.NetworkInput(valid, action, 8_000_000, 4_000_000,
        proposed, "policy recommendation", pressure, healthy = action == AsiCoordinator.BitrateAction.UP)

    @Test fun profileSwitchRequiresNewSustainedOutputInsteadOfOldSetterEvidence() {
        val asi = AsiCoordinator()
        asi.updateGroups(0, listOf(group("a", shared = false)), true)
        asi.onProfileSwitched(1_000L, "a", 30, 2_000_000, 1L)
        // First overlapping window is not post-switch evidence.
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(500, 1_500, 30, 250_000, 1L))
        for (start in 1_500L until 13_500L step 1_000L) {
            asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(start, start + 1_000, 30, 250_000, 1L))
        }
        val effect = asi.snapshot().bitrateOutputEffects.getValue("a")
        assertEquals(BitrateOutputEffect.State.OUTPUT_CONSISTENT, effect.state)
        assertEquals(12_000L, effect.durationMs)
        assertEquals(2_000_000, effect.targetBps)
        // A second codec switch invalidates the previous codec's observation.
        asi.onProfileSwitched(14_000, "a", 30, 1_000_000, 2L)
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(13_500, 14_500, 30, 100_000, 1L))
        val reset = asi.snapshot().bitrateOutputEffects.getValue("a")
        assertEquals(BitrateOutputEffect.State.AWAITING_OUTPUT, reset.state)
        assertEquals(1_000_000, reset.targetBps)
    }

    @Test fun independentNetworkAssessmentNeedsEveryFreshGroupAndSocketProgress() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false)
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(0, listOf(group("one", shared = false), group("two", shared = false)), true)
        asi.observeIndependentTransport("one", 1, true, false, true)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        asi.observeIndependentTransport("two", 2, true, false, false)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        asi.observeIndependentTransport("two", 3, true, false, true)
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().networkRisk)
        assertFalse("network alone is not combined A/V recovery evidence", asi.snapshot().recoveryEligible)
        asi.evaluateWorkload(3, listOf(AsiCoordinator.WorkloadSample("one", 60, 1000, false),
            AsiCoordinator.WorkloadSample("two", 60, 1000, false)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.snapshot().recoveryEligible)
        asi.observeIndependentTransport("one", 4, true, true, true)
        assertEquals(AsiCoordinator.Risk.CAUTION, asi.snapshot().networkRisk)
        assertFalse(asi.snapshot().recoveryEligible)
        asi.resetIndependentNetwork("one", 5)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        asi.observeMemory(20_000, false); asi.observeAudio(20_000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
    }

    @Test fun independentManualIncreaseRequiresFreshProgressAndRechecksPressureBeforeSetter() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS); asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group("a", shared = false)), true)
        val request = AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false)
        assertNull(asi.requestManualBitrates(2, listOf(request)).manualBitrates.getValue("a").commandId)
        asi.observeIndependentTransport("a", 3, true, false, false)
        assertNull(asi.requestManualBitrates(4, listOf(request)).manualBitrates.getValue("a").commandId)
        asi.observeIndependentTransport("a", 5, true, false, true)
        val accepted = asi.requestManualBitrates(6, listOf(request)).manualBitrates.getValue("a")
        asi.observeIndependentTransport("a", 7, true, true, true)
        var calls = 0
        assertFalse(asi.executeBitrate(8, "a", accepted.commandId!!) { calls++; true })
        assertEquals(0, calls)
        val down = asi.requestManualBitrates(9, listOf(request.copy(requestedBps = 2_000_000))).manualBitrates.getValue("a")
        assertTrue(asi.executeBitrate(10, "a", down.commandId!!) { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun mixedSharedAndIndependentInputsDoNotHidePressureOrMissingEvidence() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(0, listOf(group(), group("independent", shared = false)), true)
        asi.updateNetwork(1, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        asi.observeIndependentTransport("independent", 2, true, true, false)
        assertEquals(AsiCoordinator.Risk.CAUTION, asi.snapshot().networkRisk)
        asi.observeIndependentTransport("independent", 3, true, false, true)
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().networkRisk)
    }

    @Test fun simultaneousPressureAcceptsReductionButRejectsBitrateRecovery() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, status = 3, headroom = .95f, preview = 30))
        val group = asi.updateGroups(1, listOf(group(proposed = 30)), true)
        assertEquals(30, group.groups.getValue("shared").commandedFps)
        val down = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertEquals(2_000_000, down.bitrate!!.commandedBps)
        val up = asi.updateNetwork(3, network(AsiCoordinator.BitrateAction.UP, 6_000_000))
        assertNull(up.bitrate!!.commandedBps)
        assertEquals("REJECTED", up.bitrate!!.result)
        assertEquals(4_000_000, up.bitrate!!.appliedBps)
        assertTrue(up.rejected.isNotEmpty())
        assertEquals(down.sequence + 1, up.sequence)
    }

    @Test fun criticalHasPriorityAndUnknownDoesNotRestorePreviewOrFps() {
        val asi = AsiCoordinator()
        asi.updateThermal(1, thermal(1, status = 4, preview = 15))
        val critical = asi.updateGroups(2, listOf(group(proposed = 15)), true)
        assertEquals(AsiCoordinator.State.CRITICAL, critical.state)
        asi.updateThermal(3, AsiCoordinator.ThermalInput(null, 3, null, null, 60))
        val stale = asi.updateGroups(4, listOf(group(proposed = 60)), true)
        assertEquals(15, stale.previewFps)
        assertEquals(15, stale.groups.getValue("shared").commandedFps)
        assertFalse(stale.recoveryEligible)
    }

    @Test fun staleHeadroomCannotBeUsedForRecoveryAfterKnownSample() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, status = 3, headroom = .95f, preview = 30))
        asi.updateGroups(1, listOf(group(proposed = 30)), true)
        val plan = asi.updateThermal(20_000, AsiCoordinator.ThermalInput(0, 20_000, .95f, 0, 60))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, plan.thermalRisk)
        assertEquals(30, plan.previewFps)
        assertEquals(30, asi.updateGroups(20_001, listOf(group()), true).groups.getValue("shared").commandedFps)
    }

    @Test fun unknownRuntimeWorkloadBlocksRecoveryButNotADecrease() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, thermal(0))
        val limited = group("independent", 30, 1, false, false).copy(recoveryEvidenceClear = false)
        assertEquals(30, asi.updateGroups(1, listOf(limited), true).groups.getValue("independent").commandedFps)
        val proposed = limited.copy(proposedFps = 60, proposedSlots = 2)
        val heldPlan = asi.updateGroups(2, listOf(proposed), true)
        assertFalse(heldPlan.recoveryEligible)
        val held = heldPlan.groups.getValue("independent")
        assertEquals(30, held.commandedFps)
        assertEquals(1, held.commandedSlots)
        asi.observeIndependentTransport("independent", 3, true, false, true)
        val restored = asi.updateGroups(3, listOf(proposed.copy(recoveryEvidenceClear = true)), true).groups.getValue("independent")
        assertEquals(45, restored.commandedFps)
        assertEquals(2, restored.commandedSlots)
    }

    @Test fun localConsumerPressureDoesNotConstrainHealthySibling() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        val plan = asi.updateGroups(1, listOf(group("slow", 30, 1, true, false),
            group("healthy", 60, 2, false, false)), true)
        assertEquals(30, plan.groups.getValue("slow").commandedFps)
        assertEquals(1, plan.groups.getValue("slow").commandedSlots)
        assertEquals(60, plan.groups.getValue("healthy").commandedFps)
        assertEquals(2, plan.groups.getValue("healthy").commandedSlots)
    }

    @Test fun networkPressureHoldsSharedFpsRecoveryUntilNetworkRecommendationRecovers() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group(proposed = 30)), true)
        asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        val held = asi.updateGroups(3, listOf(group()), true)
        assertEquals(30, held.groups.getValue("shared").commandedFps)
        asi.updateNetwork(4, network(AsiCoordinator.BitrateAction.UP, 6_000_000))
        val restored = asi.updateGroups(5, listOf(group(proposed = 45)), true)
        assertEquals(45, restored.groups.getValue("shared").commandedFps)
        // The coordinator does not invent the next recovery step; the underlying policy supplies it.
        assertEquals(45, asi.updateGroups(6, listOf(group(proposed = 45)), true).groups.getValue("shared").commandedFps)
    }

    @Test fun failedActuatorIsNotReportedAsAppliedAndStaleCaptureBlocksRecovery() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertEquals("PENDING", plan.bitrate!!.result)
        val failed = asi.recordBitrateResult(3, 2_000_000, false, 4_000_000)
        assertEquals("FAILED", failed.bitrate!!.result)
        assertEquals(4_000_000, failed.bitrate!!.appliedBps)
        val stale = asi.updateNetwork(20_000, network(AsiCoordinator.BitrateAction.UP, 6_000_000))
        assertEquals("REJECTED", stale.bitrate!!.result)
        assertNull(stale.bitrate!!.commandedBps)
    }

    @Test fun graduallyRestoresEvenWhenUnderlyingRecommendationAdvancedWhileBlocked() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, thermal(0, status = 4, preview = 15))
        asi.updateGroups(1, listOf(group(proposed = 15)), true)
        asi.updateThermal(2, thermal(2, preview = 60))
        assertEquals(30, asi.snapshot().previewFps)
        assertEquals(30, asi.updateThermal(3, thermal(3, preview = 60)).previewFps)
        asi.updateNetwork(3, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        assertEquals(30, asi.updateGroups(4, listOf(group()), true).groups.getValue("shared").commandedFps)
        assertEquals(30, asi.updateGroups(5, listOf(group()), true).groups.getValue("shared").commandedFps)
        asi.observeMemory(120_002, false); asi.observeAudio(120_002, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(45, asi.updateThermal(120_002, thermal(120_002, preview = 60)).previewFps)
        asi.updateNetwork(120_002, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        assertEquals(45, asi.updateGroups(120_004, listOf(group()), true).groups.getValue("shared").commandedFps)
    }

    @Test fun pressureLatchClearsOnSustainedHealthyDeliveryEvenAtBitrateCeiling() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group(proposed = 30)), true)
        asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.HOLD, pressure = true))
        for (time in 0L..90_000L step 10_000L) {
            val now = time + 3
            asi.observeMemory(now, false); asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.updateThermal(now, thermal(now))
            asi.updateNetwork(now, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
            // The aggregate assessment also requires fresh workload membership.
            asi.updateGroups(now, listOf(group(proposed = 30)), true)
        }
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().networkRisk)
        assertEquals(45, asi.updateGroups(90_004, listOf(group()), true).groups.getValue("shared").commandedFps)
    }

    @Test fun newSessionDetachesOldGroupsAndPreservesPreviewSafety() {
        val old = AsiCoordinator()
        old.updateThermal(0, thermal(0, status = 4, preview = 15))
        old.updateGroups(1, listOf(group(proposed = 15)), true)
        val next = old.nextSession()
        old.updateGroups(2, listOf(group(proposed = 15)), true)
        assertTrue(next.snapshot().groups.isEmpty())
        assertEquals(15, next.snapshot().previewFps)
    }

    @Test fun headroomTrendUsesDistinctFreshSamplesAndDoesNotInferTemperature() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, headroom = .3f))
        asi.updateThermal(10_000, thermal(10_000, headroom = .35f))
        assertEquals(AsiCoordinator.HeadroomTrend.UNKNOWN, asi.snapshot().headroomTrend)
        asi.updateThermal(20_000, thermal(20_000, headroom = .45f))
        assertEquals(AsiCoordinator.HeadroomTrend.RISING, asi.snapshot().headroomTrend)
        val stale = asi.updateThermal(40_000, AsiCoordinator.ThermalInput(0, 40_000, .45f, 20_000, 60))
        assertEquals(AsiCoordinator.HeadroomTrend.UNKNOWN, stale.headroomTrend)
        asi.updateThermal(50_000, thermal(50_000, headroom = .25f))
        asi.updateThermal(60_000, thermal(60_000, headroom = .20f))
        asi.updateThermal(70_000, thermal(70_000, headroom = .15f))
        assertEquals(AsiCoordinator.HeadroomTrend.FALLING, asi.snapshot().headroomTrend)
    }

    @Test fun snapshotPreservesIndividualTimesAndDoesNotClaimSimultaneity() {
        val asi = AsiCoordinator()
        asi.observeMemory(1_000, false); asi.observeAudio(1_000, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(1_000, thermal(1_000))
        asi.updateGroups(3_000, listOf(group()), true)
        val plan = asi.updateNetwork(5_000, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        val snapshot = plan.measurements!!
        assertEquals(5_000L, snapshot.capturedAtMs)
        assertEquals(4_000L, snapshot.thermalStatus.ageMs)
        assertEquals(4_000L, snapshot.memoryLow.ageMs)
        assertEquals(2_000L, snapshot.groups.ageMs)
        assertEquals(0L, snapshot.network.ageMs)
        assertEquals(AsiCoordinator.Confidence.OBSERVED_INPUTS, snapshot.confidence)
        val expired = asi.updateNetwork(20_001, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        assertEquals(AsiCoordinator.Freshness.STALE, expired.measurements!!.thermalStatus.freshness)
        assertEquals(AsiCoordinator.Freshness.STALE, expired.measurements!!.memoryLow.freshness)
        assertFalse(expired.recoveryEligible)
    }

    @Test fun unknownOrPressuredSiblingBlocksSharedBitrateRecovery() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val unknown = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.UP, 6_000_000).copy(healthy = false))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, unknown.networkRisk)
        assertNull(unknown.bitrate!!.commandedBps)
        val pressure = asi.updateNetwork(3, network(AsiCoordinator.BitrateAction.UP, 6_000_000).copy(pressure = true, healthy = false))
        assertEquals(AsiCoordinator.Risk.CAUTION, pressure.networkRisk)
        assertNull(pressure.bitrate!!.commandedBps)
        assertEquals(6_000_000, asi.updateNetwork(4, network(AsiCoordinator.BitrateAction.UP, 6_000_000)).bitrate!!.commandedBps)
    }

    @Test fun unhealthyCaptureCannotBeReportedStableOrRecoveryEligible() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), false)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        assertEquals(AsiCoordinator.State.CAUTION, plan.state)
        assertFalse(plan.recoveryEligible)
    }

    @Test fun noEncoderGroupsCannotBeReportedStable() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, emptyList(), true)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        assertEquals(AsiCoordinator.State.INITIALIZING, plan.state)
        assertFalse(plan.recoveryEligible)
    }

    @Test fun validButUnconfirmedNetworkIsUnknown() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.HOLD))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, plan.networkRisk)
        assertFalse(plan.recoveryEligible)
    }

    @Test fun manualIncreaseNeedsEvidenceButDecreaseSurvivesPressure() {
        val asi = AsiCoordinator()
        asi.updateThermal(1, thermal(1, status = 4, preview = 15))
        asi.updateGroups(2, listOf(group(proposed = 15)), true)
        val request = AsiCoordinator.ManualBitrateRequest("shared", 6_000_000, 4_000_000, true)
        val held = asi.requestManualBitrates(3, listOf(request)).manualBitrates.getValue("shared")
        assertEquals("REJECTED", held.result)
        assertNull(held.commandedBps)
        val down = asi.requestManualBitrates(4, listOf(request.copy(requestedBps = 2_000_000)))
        assertEquals(2_000_000, down.manualBitrates.getValue("shared").commandedBps)
        val failure = asi.recordManualBitrateResult(5, "shared", 2_000_000, false)
        assertEquals("FAILED", failure.manualBitrates.getValue("shared").result)
        assertEquals(4_000_000, failure.manualBitrates.getValue("shared").lastTargetBps)
        asi.requestManualBitrates(6, listOf(request.copy(requestedBps = 2_000_000)))
        val success = asi.recordManualBitrateResult(7, "shared", 2_000_000, true)
        assertEquals("SETTER_RETURNED_UNVERIFIED", success.manualBitrates.getValue("shared").result)
    }

    @Test fun manualDecisionsIsolateIndependentGroups() {
        val asi = AsiCoordinator()
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group("slow", 30, 1, true, false), group("healthy", shared = false)), true)
        asi.observeIndependentTransport("slow", 1, true, true, true)
        asi.observeIndependentTransport("healthy", 1, true, false, true)
        val decisions = asi.requestManualBitrates(2, listOf(
            AsiCoordinator.ManualBitrateRequest("slow", 6_000_000, 4_000_000, false),
            AsiCoordinator.ManualBitrateRequest("healthy", 6_000_000, 4_000_000, false)))
        assertNull(decisions.manualBitrates.getValue("slow").commandedBps)
        assertEquals(6_000_000, decisions.manualBitrates.getValue("healthy").commandedBps)
    }

    @Test fun olderGroupAndNetworkEventsCannotReplaceNewerEvidence() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(10, listOf(group()), true)
        val first = asi.updateNetwork(20, network(AsiCoordinator.BitrateAction.HOLD).copy(healthy = true))
        asi.updateGroups(9, listOf(group(proposed = 15)), false)
        val result = asi.updateNetwork(19, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertEquals(first.sequence, result.sequence)
        assertEquals(60, result.groups.getValue("shared").commandedFps)
        assertEquals(AsiCoordinator.Risk.CLEAR, result.networkRisk)
    }

    @Test fun mislabeledReductionCannotBypassIncreaseSafety() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0, status = 4, preview = 15))
        asi.updateGroups(1, listOf(group(proposed = 15)), true)
        val result = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.DOWN, 6_000_000))
        assertNull(result.bitrate!!.commandedBps)
        assertEquals("REJECTED", result.bitrate!!.result)
    }

    @Test fun oldNetworkEventCannotReplayPendingActuatorCommand() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val pending = asi.updateNetwork(10, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertEquals(2_000_000, pending.bitrate!!.commandedBps)
        val old = asi.updateNetwork(9, network(AsiCoordinator.BitrateAction.DOWN, 2_000_000))
        assertNull(old.bitrate!!.commandedBps)
        assertEquals("REJECTED", old.bitrate!!.result)
    }

    @Test fun unknownNetworkAndInvalidSignalsDoNotInventCapacity() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, thermal(0))
        asi.updateGroups(1, listOf(group()), true)
        val plan = asi.updateNetwork(2, network(AsiCoordinator.BitrateAction.UP, 6_000_000, valid = false))
        assertEquals(AsiCoordinator.Risk.UNKNOWN, plan.networkRisk)
        assertNull(plan.bitrate!!.commandedBps)
    }

    @Test fun staleAndConcurrentTransactionReportsCannotDisplaceOwnerOrResurrectTerminalState() {
        val asi = AsiCoordinator()
        asi.observeMediaTransaction(100, 4, "g1", "SWITCHED_AWAITING_DOWNSTREAM", "owner")
        asi.observeMediaTransaction(101, 5, "g1", "REJECTED_CONSTRAINTS", "concurrent")
        assertEquals(4L, asi.snapshot().mediaTransactions.getValue("g1").id)
        asi.observeMediaTransaction(102, 4, "g1", "ROLLBACK_UNVERIFIED", "unknown")
        asi.observeMediaTransaction(103, 4, "g1", "COMMITTED_DOWNSTREAM_VERIFIED", "late")
        asi.observeMediaTransaction(104, 3, "g1", "COMMITTED_DOWNSTREAM_VERIFIED", "old")
        assertEquals("ROLLBACK_UNVERIFIED", asi.snapshot().mediaTransactions.getValue("g1").state)
        asi.observeMediaTransaction(105, 5, "g1", "REQUESTED", "new")
        assertEquals(5L, asi.snapshot().mediaTransactions.getValue("g1").id)
        asi.observeMediaTransaction(104, 5, "g1", "PREPARED_CANDIDATE", "stale time")
        assertEquals("REQUESTED", asi.snapshot().mediaTransactions.getValue("g1").state)
    }

    @Test fun inFlightMediaTransactionHoldsIndependentBitrateAndFpsRecovery() {
        val asi = AsiCoordinator()
        asi.observeMemory(1_000L, false)
        asi.observeAudio(1_000L, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(1_000L, thermal(1_000L, status = 0, headroom = 0.2f))
        asi.observeIndependentTransport("g1", 1_000L, valid = true, pressure = false, transportProgress = true)
        asi.updateGroups(1_000L, listOf(group("g1", proposed = 30, slots = 2, pressure = false, shared = false)), true)

        asi.observeMediaTransaction(1_500L, 1L, "g1", "SWITCHED_AWAITING_DOWNSTREAM", "awaiting downstream")
        val heldGroupPlan = asi.updateGroups(2_000L, listOf(group("g1", proposed = 60, slots = 2, pressure = false, shared = false)), true)
        assertEquals(30, heldGroupPlan.groups.getValue("g1").commandedFps)

        val heldNetPlan = asi.evaluateIndependentNetwork(
            "g1",
            SustainableAbrPolicy.Sample(
                nowMs = 2_500L,
                bytesSendTotal = 100_000L,
                appliedBps = 6_000_000,
                requestedBps = 6_000_000,
                profileMinBps = 1_500_000,
                signalValid = true,
                queuePressure = true
            ),
            "1080p",
            30,
            automatic = true,
            transportProgress = true
        )
        assertEquals("HOLD", heldNetPlan.independentBitrates.getValue("g1").result)
        assertTrue(heldNetPlan.independentBitrates.getValue("g1").reason.contains("Media transaction in flight"))
    }

    @Test fun consecutiveFpsRecoveryRollbacksEscalateCooldownAndHoldSessionAtThree() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("g1", 60, 1_000L, false)
        var target = 60
        fun tick(time: Long, frames: Long) {
            asi.observeMemory(time, false)
            asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, if (time == 0L) 4 else 0, time, if (time == 0L) 0.95f else 0.2f, time)
            asi.observeIndependentTransport("g1", time, true, false, true)
            val cadence = if (time == 0L) null else EncoderCadenceTracker.Observation(time, 2_000L, frames, frames / 2.0)
            val e = asi.evaluateWorkload(
                time,
                listOf(sample.copy(encodedCadence = cadence)),
                true,
                AudioEncodedProgress.State.LOCAL_PROGRESS
            )
            assertTrue(asi.executeWorkload(e, { time }) {
                target = it.plan.groups.getValue("g1").commandedFps
            })
        }

        // Initial critical thermal drops g1 to 15 fps
        tick(0L, 0L)
        assertEquals(15, target)

        // Trial #1 at t = 121_000 (15 -> 30)
        for (time in 1_000L..121_000L step 2_000L) tick(time, 30L)
        assertEquals(30, target)

        // Rollback #1 at t = 141_000 (streak = 1, 120s cooldown)
        for (time in 123_000L..141_000L step 2_000L) tick(time, 30L)
        assertEquals(15, target)

        // Trial #2 after 120s cooldown (t = 261_000: 15 -> 30)
        for (time in 143_000L..261_000L step 2_000L) tick(time, 30L)
        assertEquals(30, target)

        // Rollback #2 at t = 281_000 (streak = 2, escalated 240s cooldown!)
        for (time in 263_000L..281_000L step 2_000L) tick(time, 30L)
        assertEquals(15, target)

        // At +130s after Rollback #2 (t = 411_000 < 281_000 + 240_000), recovery must still be held at 15 fps!
        for (time in 283_000L..411_000L step 2_000L) tick(time, 30L)
        assertEquals(15, target)

        // After 240s cooldown (t = 521_000), Trial #3 is permitted
        for (time in 413_000L..521_000L step 2_000L) tick(time, 30L)
        assertEquals(30, target)

        // Rollback #3 at t = 541_000 (streak = 3 -> session hold!)
        for (time in 523_000L..541_000L step 2_000L) tick(time, 30L)
        assertEquals(15, target)

        // Even 300s later (t = 841_000), streak >= 3 holds recovery for the remainder of the session
        for (time in 543_000L..841_000L step 2_000L) tick(time, 30L)
        assertEquals(15, target)
    }

    @Test fun vitalsCriticalBatteryTempMemoryBytesAndPowerSaveProtectSession() {
        val asi = AsiCoordinator()
        asi.updateThermal(1_000L, thermal(1_000L, status = 1, headroom = 0.4f))
        val critPlan = asi.observeVitals(
            now = 1_500L,
            availMemoryBytes = 400_000_000L,
            totalMemoryBytes = 8_000_000_000L,
            batteryPercent = 8,
            batteryTempDeciC = 485,
            powerSaveMode = true
        )
        assertEquals(AsiCoordinator.Risk.CRITICAL, critPlan.thermalRisk)
        assertTrue(critPlan.memoryPreviewLimited)

        // Cool down thermal and clear low memory, but keep powerSaveMode = true -> FPS recovery held
        asi.updateThermal(65_000L, thermal(65_000L, status = 0, headroom = 0.2f))
        asi.observeMemory(5_000L, false)
        asi.observeMemory(66_000L, false)
        asi.observeAudio(66_000L, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.observeIndependentTransport("g1", 66_000L, valid = true, pressure = false, transportProgress = true)
        asi.observeVitals(
            now = 66_000L,
            availMemoryBytes = 4_000_000_000L,
            totalMemoryBytes = 8_000_000_000L,
            batteryPercent = 50,
            batteryTempDeciC = 350,
            powerSaveMode = true
        )
        asi.updateGroups(66_000L, listOf(group("g1", proposed = 30, slots = 2, pressure = false, shared = false)), true)
        val heldByPowerSave = asi.updateGroups(190_000L, listOf(group("g1", proposed = 60, slots = 2, pressure = false, shared = false)), true)
        assertEquals(30, heldByPowerSave.groups.getValue("g1").commandedFps)
    }
    @Test fun rollbackHoldClearsOnlyThroughExplicitRequalification() {
        val asi = AsiCoordinator()
        asi.observeMediaTransaction(100, 4, "g1", "SWITCHED_AWAITING_DOWNSTREAM")
        asi.observeMediaTransaction(101, 4, "g1", "ROLLBACK_UNVERIFIED")
        assertTrue(asi.isBitrateTargetUncertain("g1"))
        asi.observeMediaTransaction(102, 4, "g1", "ROLLED_BACK_VERIFIED")
        assertTrue(asi.isBitrateTargetUncertain("g1"))
        assertEquals("ROLLBACK_UNVERIFIED", asi.snapshot().mediaTransactions.getValue("g1").state)
        asi.observeMediaTransaction(103, 4, "g1", "ROLLED_BACK_VERIFIED", rollbackRequalified = true)
        assertFalse(asi.isBitrateTargetUncertain("g1"))
        assertEquals("ROLLED_BACK_VERIFIED", asi.snapshot().mediaTransactions.getValue("g1").state)
    }
}
