package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiCommandExecutionTest {
    private fun request(asi: AsiCoordinator, now: Long, target: Int = 2_000_000) =
        asi.requestManualBitrates(now, listOf(AsiCoordinator.ManualBitrateRequest("a", target, 4_000_000, false)))
            .manualBitrates.getValue("a")

    @Test fun staleWorkloadCompletionCannotCommitAnOwnerCallback() {
        for (mode in listOf("slow", "backwards", "superseded", "retired")) {
            val asi = AsiCoordinator()
            val sample = AsiCoordinator.WorkloadSample("a", 30, 100, false)
            val plan = asi.evaluateWorkload(100, listOf(sample), true)
            var now = 100L
            var calls = 0
            assertFalse(asi.executeWorkload(plan, { now }) {
                calls++
                when (mode) {
                    "slow" -> now = 15_101L
                    "backwards" -> now = 99L
                    "superseded" -> asi.evaluateWorkload(101, listOf(sample), true)
                    "retired" -> asi.retire()
                }
            })
            assertEquals(1, calls)
            // An uncertain callback is never allowed to run twice as a replay.
            assertFalse(asi.executeWorkload(plan, { 100 }) { calls++ })
            assertEquals(1, calls)
            if (mode != "retired") assertEquals(FpsOutputEffect.State.APPLICATION_FAILED,
                asi.snapshot().fpsOutputEffects.getValue("a").state)
        }
    }

    @Test fun sameValueCommandsHaveUniqueIdsAndOldCannotExecute() {
        val asi = AsiCoordinator()
        val first = request(asi, 1); val second = request(asi, 2)
        assertTrue(first.commandId != second.commandId)
        var calls = 0
        assertFalse(asi.executeBitrate(3, "a", first.commandId!!) { calls++; true })
        assertTrue(asi.executeBitrate(3, "a", second.commandId!!) { calls++; true })
        assertEquals(1, calls)
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("a").result)
        assertFalse(asi.executeBitrate(4, "a", second.commandId!!) { calls++; true })
    }

    @Test fun bitrateOwnerValidationCannotApplyExpiredRetiredOrSupersededCommands() {
        for (mode in listOf("slow", "backwards", "retired", "superseded")) {
            val asi = AsiCoordinator()
            val command = request(asi, 100).commandId!!
            var now = 100L
            var calls = 0
            var newer: Long? = null
            assertFalse(asi.executeBitrate(100, "a", command, clock = { now }, validate = {
                when (mode) {
                    "slow" -> now = 15_101
                    "backwards" -> now = 99
                    "retired" -> asi.retire()
                    "superseded" -> newer = request(asi, 101, 1_000_000).commandId
                }
                true
            }) { calls++; true })
            assertEquals(0, calls)
            assertFalse(asi.executeBitrate(100, "a", command) { calls++; true })
            if (newer != null) {
                assertTrue(asi.executeBitrate(101, "a", newer!!) { calls++; true })
                assertEquals(1, calls)
            }
        }
    }

    @Test fun bitrateIncreaseRechecksFreshSafetyEvidenceAfterOwnerValidation() {
        val asi = AsiCoordinator()
        val command = sharedIncrease(asi)
        var now = 2L
        var calls = 0
        assertFalse(asi.executeBitrate(2, "shared", command, clock = { now }, validate = {
            now = 5_002 // input audio at 1 is now older than five seconds
            true
        }) { calls++; true })
        assertEquals(0, calls)
    }

    @Test fun failedSetterInvalidatesOldProofHoldsAutomaticAndRequiresSafeManualResubmission() {
        var presentation = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { presentation = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
        fun clear(time: Long) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            asi.updateGroups(time, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false),
                AsiCoordinator.GroupInput("b", 30, 30, 2, false)), true)
            asi.observeIndependentTransport("a", time, true, false, true)
            asi.observeIndependentTransport("b", time, true, false, true)
        }
        clear(1)
        val initial = request(asi, 2)
        assertTrue(asi.executeBitrate(2, "a", initial.commandId!!) { true })
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(3, 1003, 30, 2000))
        assertTrue(asi.snapshot().executedBitrates.containsKey("a"))
        val failed = request(asi, 1004, 1_000_000)
        assertFalse(asi.executeBitrate(1004, "a", failed.commandId!!) { throw IllegalStateException("partial apply") })
        assertTrue(asi.isBitrateTargetUncertain("a"))
        assertFalse(asi.snapshot().executedBitrates.containsKey("a"))
        assertFalse(asi.snapshot().recoveryEligible)
        asi.observeEncodedOutput("a", EncoderOutputEvidence.Window(1005, 2005, 30, 2000))
        assertFalse(asi.snapshot().executedBitrates.containsKey("a"))
        assertTrue(AsiControlModel.render(presentation, 2005, true).commands.any { it.value.contains("Unknown after failed command") })
        assertTrue(presentation.history.any { it.title == "Bitrate target uncertain" })
        var calls = 0
        for (n in 1..6) {
            val now = 2_000L + n * 5_000L
            val sample = SustainableAbrPolicy.Sample(now, n * 625_000L, 4_000_000, 8_000_000, 2_000_000, true, true)
            val decision = asi.evaluateIndependentNetwork("a", sample, "720p", 30, true, true).independentBitrates.getValue("a")
            assertEquals(null, decision.commandId)
        }
        asi.observeMemory(32_001, true)
        val held = request(asi, 32_001, 1_000_000)
        assertEquals("REJECTED", held.result)
        assertTrue(asi.isBitrateTargetUncertain("a"))
        for (time in 33_000L..93_000L step 10_000) clear(time)
        val retry = request(asi, 93_001, 1_000_000)
        assertTrue(asi.executeBitrate(93_001, "a", retry.commandId!!) { calls++; true })
        assertEquals(1, calls)
        assertFalse(asi.isBitrateTargetUncertain("a"))
        assertEquals("SETTER_RETURNED_UNVERIFIED", asi.snapshot().manualBitrates.getValue("a").result)
        assertTrue(presentation.history.any { it.title == "Bitrate target resubmitted" })
        assertTrue(asi.nextSession().snapshot().uncertainBitrateGroups.isEmpty())
    }

    private fun sharedIncrease(asi: AsiCoordinator): Long {
        asi.observeMemory(1, false); asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(1, 0, 1, .2f, 1)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        return checkNotNull(asi.updateNetwork(2, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.UP,
            8_000_000, 4_000_000, 4_600_000, "probe", healthy = true)).bitrate?.commandId)
    }

    @Test fun failedAutomaticIncreaseBestEffortRestoresLowerSubmissionButStaysUnknown() {
        val asi = AsiCoordinator(); val id = sharedIncrease(asi); val calls = mutableListOf<Int>()
        assertFalse(asi.executeBitrate(2, "shared", id, validate = { true }) { target ->
            calls += target
            target == 4_000_000
        })
        assertEquals(listOf(4_600_000, 4_000_000), calls)
        assertTrue(asi.isBitrateTargetUncertain("shared"))
        assertEquals(AsiCoordinator.BitrateRestore(id, 4_000_000, true), asi.snapshot().bitrateRestores["shared"])
        assertTrue(asi.failedBitrateMessage("shared", id).contains("remains unknown"))
        assertFalse(asi.snapshot().recoveryEligible)
    }

    @Test fun restoreIsSkippedWhenOwnerChangesOrCommandExpiresDuringFailure() {
        for (expired in listOf(false, true)) {
            val asi = AsiCoordinator(); val id = sharedIncrease(asi)
            var valid = true; var time = 2L; val calls = mutableListOf<Int>()
            assertFalse(asi.executeBitrate(2, "shared", id, clock = { time }, validate = { valid }) { target ->
                calls += target
                if (expired) time = 20_000 else valid = false
                false
            })
            assertEquals(listOf(4_600_000), calls)
            assertTrue(asi.isBitrateTargetUncertain("shared"))
            assertEquals(null, asi.snapshot().bitrateRestores["shared"])
        }
    }

    @Test fun unsuccessfulRestoreAndReentrantRetirementStayUncertain() {
        for (retire in listOf(false, true)) {
            val asi = AsiCoordinator(); val id = sharedIncrease(asi); val calls = mutableListOf<Int>()
            assertFalse(asi.executeBitrate(2, "shared", id) { target ->
                calls += target
                if (retire) asi.retire()
                false
            })
            assertEquals(if (retire) listOf(4_600_000) else listOf(4_600_000, 4_000_000), calls)
            assertTrue(asi.isBitrateTargetUncertain("shared"))
            if (!retire) {
                assertEquals(false, asi.snapshot().bitrateRestores["shared"]?.setterReturned)
                assertTrue(asi.failedBitrateMessage("shared", id).contains("restoration failed"))
            }
        }
    }

    @Test fun failedAutomaticDecreaseDoesNotRestoreHigherTarget() {
        val asi = AsiCoordinator()
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val id = checkNotNull(asi.updateNetwork(2, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN,
            8_000_000, 4_000_000, 3_000_000, "pressure")).bitrate?.commandId)
        val calls = mutableListOf<Int>()
        assertFalse(asi.executeBitrate(2, "shared", id) { target -> calls += target; false })
        assertEquals(listOf(3_000_000), calls)
        assertTrue(asi.isBitrateTargetUncertain("shared"))
        assertEquals(null, asi.snapshot().bitrateRestores["shared"])
    }

    @Test fun failedGroupDoesNotStopAnIndependentSiblingAndSharedAutoIsFenced() {
        val asi = AsiCoordinator()
        val a = request(asi, 0)
        assertFalse(asi.executeBitrate(0, "a", a.commandId!!) { false })
        val b = asi.requestManualBitrates(1, listOf(AsiCoordinator.ManualBitrateRequest("b", 2_000_000, 4_000_000, false))).manualBitrates.getValue("b")
        assertTrue(asi.executeBitrate(1, "b", b.commandId!!) { true })
        assertTrue(asi.isBitrateTargetUncertain("a"))
        assertFalse(asi.isBitrateTargetUncertain("b"))
        asi.updateGroups(2, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val first = asi.updateNetwork(2, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN, 8_000_000, 8_000_000, 6_000_000, "pressure"))
        assertFalse(asi.executeBitrate(2, "shared", first.bitrate!!.commandId!!) { false })
        val rejected = asi.updateNetwork(3, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN, 8_000_000, 8_000_000, 6_000_000, "pressure"))
        assertEquals(null, rejected.bitrate!!.commandId)
        assertTrue(rejected.bitrate!!.reason.contains("unknown"))
    }

    @Test fun contradictorySameTimeCaptureSamplesCannotAuthorizeAutomaticActuation() {
        val asi = AsiCoordinator()
        val group = AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)
        asi.updateGroups(1, listOf(group), false)
        asi.updateGroups(1, listOf(group), true)
        asi.updateGroups(1, listOf(group), true) // repetition must not clear the conflict
        val pressure = AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN,
            8_000_000, 8_000_000, 6_000_000, "pressure")
        val old = asi.updateNetwork(1, pressure).bitrate!!.commandId!!
        var calls = 0
        assertFalse(asi.executeBitrate(1, "shared", old) { calls++; true })
        assertEquals(0, calls)
        asi.updateGroups(2, listOf(group), true)
        val fresh = asi.updateNetwork(2, pressure).bitrate!!.commandId!!
        assertTrue(asi.executeBitrate(2, "shared", fresh) { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun conflictingWorkloadSamplesRetireLearningAndRequireANewerObservation() {
        val observed = mutableListOf<AdaptiveWorkloadLearning.Sample>()
        val asi = AsiCoordinator().nextSession(workloadObserver = { observed.add(it) })
        val sample = listOf(AsiCoordinator.WorkloadSample("a", 30, 100, false))
        val first = asi.evaluateWorkload(1000, sample, true)
        assertTrue(first.accepted)
        val duplicate = asi.evaluateWorkload(1000, sample, true)
        assertFalse(duplicate.accepted)
        assertEquals(1, observed.size)
        val conflict = asi.evaluateWorkload(1000, sample.map { it.copy(backpressured = true) }, true)
        assertFalse(conflict.accepted)
        assertEquals(2, observed.size)
        assertFalse(observed.last().unchangedBitrates)
        assertEquals(AsiCoordinator.Freshness.MISSING, asi.snapshot().measurements!!.captureHealthy.freshness)
        assertFalse(asi.snapshot().recoveryEligible)
        assertFalse(asi.evaluateWorkload(1000, sample, true).accepted)
        assertTrue(asi.evaluateWorkload(1001, sample, true).accepted)
    }

    @Test fun disappearingAndReappearingGroupCannotReviveAnOldPendingCommand() {
        val asi = AsiCoordinator()
        val group = AsiCoordinator.GroupInput("a", 30, 30, 2, false)
        asi.updateGroups(1, listOf(group), true)
        val pending = request(asi, 2)
        asi.updateGroups(3, emptyList(), false)
        asi.updateGroups(4, listOf(group), true)
        var calls = 0
        assertFalse(asi.executeBitrate(5, "a", pending.commandId!!) { calls++; true })
        assertEquals(0, calls)
        assertEquals("SUPERSEDED", asi.snapshot().manualBitrates.getValue("a").result)
        val fresh = request(asi, 6)
        assertTrue(asi.executeBitrate(6, "a", fresh.commandId!!) { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun timeoutRetirementAndSessionReplacementPreventExecution() {
        val asi = AsiCoordinator(); var calls = 0
        val timed = request(asi, 0)
        assertFalse(asi.executeBitrate(15_001, "a", timed.commandId!!) { calls++; true })
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
        val pending = request(asi, 16_000)
        val next = asi.nextSession()
        assertTrue(asi.sessionId != next.sessionId)
        assertFalse(asi.executeBitrate(16_001, "a", pending.commandId!!) { calls++; true })
        assertFalse(next.executeBitrate(16_001, "a", pending.commandId!!) { calls++; true })
        assertEquals(0, calls)
    }

    @Test fun retiredProducerCannotGetOrPublishAnActionableWorkloadPlan() {
        var publications = 0
        val asi = AsiCoordinator(onDecision = { publications++ })
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1920L * 1080 * 60, false)
        assertTrue(asi.evaluateWorkload(1, listOf(sample), true).accepted)
        val before = asi.snapshot()
        val count = publications
        val next = asi.nextSession()
        val late = asi.evaluateWorkload(2, listOf(sample), true)
        assertFalse(late.accepted)
        assertTrue(late.explanations.isEmpty())
        assertEquals(before, asi.snapshot())
        assertEquals(count, publications)
        assertTrue(next.evaluateWorkload(2, listOf(sample), true).accepted)
    }

    @Test fun workloadCommandsExpireAreSupersededAndCannotReplay() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("shared", 60, 1000, false, true, false)
        val first = asi.evaluateWorkload(1, listOf(sample), true)
        val newer = asi.evaluateWorkload(2, listOf(sample), true)
        var count = 0
        assertFalse(asi.executeWorkload(first, { 2 }) { count++ })
        assertFalse(asi.executeWorkload(newer, { 15_003 }) { count++ })
        val current = asi.evaluateWorkload(15_004, listOf(sample), true)
        assertTrue(asi.executeWorkload(current, { 15_004 }) { count++ })
        assertFalse(asi.executeWorkload(current, { 15_004 }) { count++ })
        assertEquals(1, count)
    }

    @Test fun workloadAndForceRenderCannotApplyAfterRetirementOrIntoAnotherSession() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("shared", 60, 1000, false, true, false)
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        val plan = asi.evaluateWorkload(1, listOf(sample), true)
        var calls = 0
        assertTrue(asi.executeWorkload(plan, { 1 }) { calls++ })
        assertFalse(asi.executeSharedForceRender(asi.sessionId + 1, 15, 60, { 2 }) { calls++ })
        assertTrue(asi.executeSharedForceRender(asi.sessionId, 15, 60, { 2 }) { calls++ })
        val pending = asi.evaluateWorkload(3, listOf(sample), true)
        val next = asi.nextSession()
        assertFalse(asi.executeWorkload(pending, { 3 }) { calls++ })
        assertFalse(next.executeWorkload(pending, { 3 }) { calls++ })
        assertFalse(asi.executeSharedForceRender(asi.sessionId, 15, 60, { 3 }) { calls++ })
        assertEquals(2, calls)
    }

    @Test fun changedSafetyEvidenceSupersedesWorkloadAndBlocksForceRenderRecovery() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("shared", 60, 1000, false, true, false)
        asi.observeMemory(1, false); asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(1, 0, 1, .2f, 1)
        asi.updateNetwork(1, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
            4_000_000, 4_000_000, null, "healthy", healthy = true))
        val plan = asi.evaluateWorkload(2, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.executeWorkload(plan, { 2 }) {})
        var calls = 0
        assertTrue(asi.executeSharedForceRender(asi.sessionId, 60, 30, { 2 }) { calls++ })
        val pending = asi.evaluateWorkload(3, listOf(sample), true)
        asi.observeMemory(4, true)
        assertFalse(asi.executeWorkload(pending, { 4 }) { calls++ })
        assertFalse(asi.executeSharedForceRender(asi.sessionId, 60, 30, { 4 }) { calls++ })
        assertEquals(1, calls)
    }

    @Test fun failedSharedForceRenderHoldsRecoveryUntilASetterReturnsAndIsSessionFenced() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("shared", 60, 1000, false, true, false)
        asi.observeMemory(1, false); asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateThermal(1, AsiCoordinator.ThermalInput(0, 1, .2f, 1, 15))
        asi.updateNetwork(1, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
            4_000_000, 4_000_000, null, "healthy", healthy = true))
        val workload = asi.evaluateWorkload(2, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.executeWorkload(workload, { 2 }) {})
        val request = AsiCoordinator.ManualBitrateRequest("shared", 6_000_000, 4_000_000, true)
        val pending = asi.requestManualBitrates(2, listOf(request)).manualBitrates.getValue("shared")
        assertTrue(pending.commandId != null)
        assertTrue(asi.reportSharedForceRender(asi.sessionId, 60, 3, returned = false))
        assertEquals(AsiCoordinator.State.CAUTION, asi.snapshot().state)
        assertFalse(asi.snapshot().recoveryEligible)
        var writes = 0
        assertFalse(asi.executeBitrate(3, "shared", pending.commandId!!, { 3 }) { writes++; true })
        assertEquals(0, writes)
        assertEquals("REJECTED", asi.requestManualBitrates(4, listOf(request)).manualBitrates.getValue("shared").result)
        assertFalse(asi.reportSharedForceRender(asi.sessionId + 1, 60, 4, returned = true))
        assertFalse(asi.reportSharedForceRender(asi.sessionId, 30, 4, returned = true))
        assertTrue(asi.reportSharedForceRender(asi.sessionId, 60, 4, returned = true))
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue("shared").state)
        assertEquals(15, asi.updateThermal(4, AsiCoordinator.ThermalInput(0, 4, .2f, 4, 60)).previewFps)
        assertEquals("REJECTED", asi.requestManualBitrates(4, listOf(request)).manualBitrates.getValue("shared").result)
        for (time in listOf(2_005L, 4_005L, 6_005L)) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "healthy", healthy = true))
            val cadence = EncoderCadenceTracker.Observation(time, 2_000, 120, 60.0)
            asi.evaluateWorkload(time, listOf(sample.copy(encodedCadence = cadence)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        }
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, asi.snapshot().fpsOutputEffects.getValue("shared").state)
        assertEquals(30, asi.updateThermal(6_005, AsiCoordinator.ThermalInput(0, 6_005, .2f, 6_005, 60)).previewFps)
        assertTrue(asi.requestManualBitrates(6_005, listOf(request)).manualBitrates.getValue("shared").commandId != null)
        asi.retire()
        assertFalse(asi.reportSharedForceRender(asi.sessionId, 60, 6_006, returned = false))
    }

    @Test fun forceRenderFailureDoesNotBlockSafeDownshiftOrIndependentSibling() {
        val asi = AsiCoordinator()
        asi.observeMemory(1, false); asi.observeAudio(1, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(1, 0, 1, .2f, 1)
        asi.updateNetwork(1, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
            4_000_000, 4_000_000, null, "healthy", healthy = true))
        asi.observeIndependentTransport("sibling", 1, true, false, true)
        val shared = AsiCoordinator.WorkloadSample("shared", 60, 1000, false, true, false,
            localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)
        val sibling = AsiCoordinator.WorkloadSample("sibling", 60, 1000, false,
            localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)
        val initial = asi.evaluateWorkload(2, listOf(shared, sibling), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.executeWorkload(initial, { 2 }) {})
        assertTrue(asi.reportSharedForceRender(asi.sessionId, 60, 3, returned = false))
        val observation = asi.evaluateWorkload(4, listOf(shared, sibling), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(WorkloadAssessment.State.UNKNOWN, observation.plan.workloadAssessment.groups.getValue("shared"))
        assertEquals(WorkloadAssessment.State.LOCAL_PROGRESS, observation.plan.workloadAssessment.groups.getValue("sibling"))
        val requests = listOf(
            AsiCoordinator.ManualBitrateRequest("shared", 2_000_000, 4_000_000, true),
            AsiCoordinator.ManualBitrateRequest("sibling", 6_000_000, 4_000_000, false))
        val decisions = asi.requestManualBitrates(4, requests).manualBitrates
        val sharedCommand = checkNotNull(decisions.getValue("shared").commandId)
        val siblingCommand = checkNotNull(decisions.getValue("sibling").commandId)
        var writes = 0
        assertTrue(asi.executeBitrate(4, "shared", sharedCommand, { 4 }) { writes++; true })
        assertTrue(asi.executeBitrate(4, "sibling", siblingCommand, { 4 }) { writes++; true })
        assertEquals(2, writes)
    }

    @Test fun unappliedRecoveryDoesNotBecomeAnAppliedBaseline() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        val constrained = asi.evaluateWorkload(0, listOf(sample), true)
        assertEquals(15, constrained.plan.groups.getValue("a").commandedFps)
        assertTrue(asi.executeWorkload(constrained, { 0 }) {})
        for (time in 1_000L..121_000L step 2_000L) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            // Recovery also requires fresh post-command codec cadence evidence.
            val evidence = EncoderCadenceTracker.Observation(time, 2_000, 30, 15.0)
            asi.observeIndependentTransport("a", time, true, false, true)
            val result = asi.evaluateWorkload(time, listOf(sample.copy(encodedCadence = evidence)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            if (time < 121_000L) assertTrue(asi.executeWorkload(result, { time }) {})
            else assertEquals(30, result.plan.groups.getValue("a").commandedFps)
        }
        // The 30 FPS proposal above never reached the owner; policy history has
        // nevertheless advanced. New memory pressure must not let it slip through.
        asi.observeMemory(122_000, true)
        val late = asi.evaluateWorkload(122_000, listOf(sample), true)
        assertEquals(30, late.plan.groups.getValue("a").commandedFps)
        var called = false
        assertFalse(asi.executeWorkload(late, { 122_000 }) { called = true })
        assertFalse(called)
    }

    @Test fun ownerWorkloadValidationCanRejectBeforeAnyMutationAndCannotReplay() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        val plan = asi.evaluateWorkload(100, listOf(sample), true)
        var calls = 0
        assertFalse(asi.executeWorkload(plan, { 100 }, validate = { false }) { calls++ })
        assertEquals(0, calls)
        assertTrue(asi.executeWorkload(plan, { 100 }, validate = { true }) { calls++ })
        assertEquals(1, calls)
        assertFalse(asi.executeWorkload(plan, { 100 }, validate = { true }) { calls++ })
        assertEquals(1, calls)
    }

    @Test fun ownerValidationCannotCompleteAnExpiredOrSupersededWorkload() {
        for (mode in listOf("slow", "backwards", "reentrant")) {
            val asi = AsiCoordinator()
            val plan = asi.evaluateWorkload(100, listOf(AsiCoordinator.WorkloadSample("a", 60, 1000, false)), true)
            var now = 100L; var outer = 0; var inner = 0
            assertFalse(asi.executeWorkload(plan, { now }, validate = {
                when (mode) {
                    "slow" -> now = 15_101L
                    "backwards" -> now = 99L
                    else -> assertTrue(asi.executeWorkload(plan, { now }) { inner++ })
                }
                true
            }) { outer++ })
            assertEquals(0, outer)
            assertEquals(if (mode == "reentrant") 1 else 0, inner)
        }
    }

    @Test fun retirementWaitsForInFlightWorkloadAndRejectsSubsequentApplication() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        val plan = asi.evaluateWorkload(1, listOf(sample), true)
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val retired = java.util.concurrent.CountDownLatch(1)
        val worker = Thread {
            asi.executeWorkload(plan, { 1 }) {
                entered.countDown()
                check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
            }
        }
        worker.start()
        assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val stopper = Thread { asi.retire(); retired.countDown() }
        stopper.start()
        try {
            assertFalse(retired.await(100, java.util.concurrent.TimeUnit.MILLISECONDS))
        } finally { release.countDown() }
        worker.join(5_000); stopper.join(5_000)
        assertTrue(retired.await(5, java.util.concurrent.TimeUnit.SECONDS))
        var called = false
        assertFalse(asi.executeWorkload(plan, { 2 }) { called = true })
        assertFalse(called)
    }

    @Test fun manualDecisionSupersedesPendingAutomaticCommand() {
        val asi = AsiCoordinator()
        val auto = asi.updateNetwork(1, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN,
            4_000_000, 4_000_000, 2_000_000, "pressure")).bitrate!!
        val manual = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest("shared", 2_000_000, 4_000_000, true)))
        assertEquals("SUPERSEDED", manual.bitrate!!.result)
        var calls = 0
        assertFalse(asi.executeBitrate(3, "shared", auto.commandId!!) { calls++; true })
        assertTrue(asi.executeBitrate(3, "shared", manual.manualBitrates.getValue("shared").commandId!!) { calls++; true })
        assertEquals(1, calls)
    }

    @Test fun increasedWorkIsRevalidatedAgainstNewThermalPressure() {
        val asi = AsiCoordinator()
        asi.updateThermal(0, AsiCoordinator.ThermalInput(0, 0, .3f, 0, 60))
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 60, 60, 2, false)), true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        val decision = asi.requestManualBitrates(2, listOf(AsiCoordinator.ManualBitrateRequest("a", 6_000_000, 4_000_000, false))).manualBitrates.getValue("a")
        asi.updateThermal(3, AsiCoordinator.ThermalInput(4, 3, .95f, 3, 15))
        var called = false
        assertFalse(asi.executeBitrate(4, "a", decision.commandId!!) { called = true; true })
        assertFalse(called)
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
    }
    @Test fun commandExpirationUsesTimeAfterAcquiringCoordinatorLock() {
        val asi = AsiCoordinator()
        val pending = request(asi, 0)
        var calls = 0
        assertFalse(asi.executeBitrate(1, "a", pending.commandId!!, clock = { 15_001L }) { calls++; true })
        assertEquals(0, calls)
        assertEquals("REJECTED", asi.snapshot().manualBitrates.getValue("a").result)
    }
    @Test fun independentSameTimestampConflictCannotBecomeClearOrExecutePendingAuto() {
        val asi = AsiCoordinator()
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        asi.observeIndependentTransport("a", 1, true, true, true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        assertFalse(asi.snapshot().recoveryEligible)
        asi.observeIndependentTransport("a", 2, true, false, true)
        assertTrue(asi.snapshot().independentNetworks.getValue("a").valid)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").queuePressure)

        var proposal: AsiCoordinator.ManualBitratePlan? = null
        for (n in 1..4) {
            val now = n * 5_000L
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
            val sample = SustainableAbrPolicy.Sample(now, n * 625_000L, 8_000_000, 8_000_000,
                4_000_000, true, true, 1_000_000.0, 0)
            proposal = asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true, true).independentBitrates.getValue("a")
        }
        val command = checkNotNull(proposal?.commandId)
        asi.observeIndependentTransport("a", 20_000, true, false, true)
        var calls = 0
        assertFalse(asi.executeBitrate(20_000, "a", command) { calls++; true })
        assertEquals(0, calls)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        assertFalse(asi.isBitrateTargetUncertain("a"))
    }
    @Test fun conflictingDuplicateEvaluationInvalidatesPriorIndependentEvidence() {
        val asi = AsiCoordinator()
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        val sample = SustainableAbrPolicy.Sample(1, 0, 8_000_000, 8_000_000, 4_000_000, true, false, 8_000_000.0)
        asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true, true)
        val rejected = asi.evaluateIndependentNetwork("a", sample.copy(queuePressure = true), "1080p", 30, true, true)
        assertEquals("REJECTED", rejected.independentBitrates.getValue("a").result)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        asi.observeIndependentTransport("a", 1, true, false, true)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        asi.resetIndependentNetwork("a", 1)
        asi.observeIndependentTransport("a", 1, true, false, true)
        assertFalse(asi.snapshot().independentNetworks.containsKey("a"))
        asi.observeIndependentTransport("a", 2, true, false, true)
        assertTrue(asi.snapshot().independentNetworks.getValue("a").valid)
    }

    @Test fun conflictingIndependentObservationRetiresLearningAndLeavesSiblingIntact() {
        val samples = mutableListOf<AdaptiveWorkloadLearning.Sample>()
        val asi = AsiCoordinator().nextSession(workloadObserver = { samples.add(it) })
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false),
            AsiCoordinator.GroupInput("b", 30, 30, 2, false)), true)
        asi.observeIndependentTransport("a", 1, true, false, true)
        asi.observeIndependentTransport("b", 1, true, false, true)
        asi.observeIndependentTransport("a", 1, true, true, true)
        assertTrue(samples.isNotEmpty())
        assertFalse(samples.last().unchangedBitrates)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        assertTrue(asi.snapshot().independentNetworks.getValue("b").valid)
    }

    @Test fun sharedSameTimestampConflictRetiresPendingAndCannotRestoreClearEvidence() {
        val samples = mutableListOf<AdaptiveWorkloadLearning.Sample>()
        val asi = AsiCoordinator().nextSession(workloadObserver = { samples.add(it) })
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val pressure = AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.DOWN,
            8_000_000, 8_000_000, 6_000_000, "pressure", pressure = true)
        val command = checkNotNull(asi.updateNetwork(1, pressure).bitrate!!.commandId)
        val clear = pressure.copy(action = AsiCoordinator.BitrateAction.HOLD, proposedBps = null,
            reason = "clear", pressure = false, healthy = true)
        asi.updateNetwork(1, clear)
        asi.updateNetwork(1, clear)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        assertFalse(asi.snapshot().recoveryEligible)
        var calls = 0
        assertFalse(asi.executeBitrate(1, "shared", command) { calls++; true })
        assertEquals(0, calls)
        assertTrue(samples.isNotEmpty())
        assertFalse(samples.last().unchangedBitrates)
        asi.updateNetwork(2, clear)
        // Prior confirmed pressure is still latched until its usual recovery interval.
        assertEquals(AsiCoordinator.Risk.CAUTION, asi.snapshot().networkRisk)
    }
    @Test fun duplicateSharedRawObservationCannotHideContradictionOrAdvancePolicy() {
        val asi = AsiCoordinator()
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        val health = SharedNetworkHealth.assess(1, listOf(SharedNetworkHealth.Destination(
            0, true, StreamHealth.HEALTHY, 1, false, 8_000_000.0)))
        val sample = SustainableAbrPolicy.Sample(1, 100, 8_000_000, 8_000_000, 4_000_000,
            true, false, 8_000_000.0, 0)
        asi.evaluateNetwork(sample, "1080p", 30, true, health)
        asi.evaluateNetwork(sample.copy(socketWriteBps = 1_000_000.0), "1080p", 30, true, health)
        asi.evaluateNetwork(sample, "1080p", 30, true, health)
        assertEquals(AsiCoordinator.Risk.UNKNOWN, asi.snapshot().networkRisk)
        assertFalse(asi.snapshot().recoveryEligible)
    }

    @Test fun independentSameTimeDifferentRawRatesAreContradictory() {
        val asi = AsiCoordinator()
        asi.updateGroups(1, listOf(AsiCoordinator.GroupInput("a", 30, 30, 2, false)), true)
        val sample = SustainableAbrPolicy.Sample(1, 100, 8_000_000, 8_000_000, 4_000_000,
            true, false, 8_000_000.0, 0)
        asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true, true)
        asi.evaluateIndependentNetwork("a", sample.copy(socketWriteBps = 1_000_000.0), "1080p", 30, true, true)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        asi.evaluateIndependentNetwork("a", sample, "1080p", 30, true, true)
        assertFalse(asi.snapshot().independentNetworks.getValue("a").valid)
        asi.evaluateIndependentNetwork("a", sample.copy(nowMs = 2), "1080p", 30, true, true)
        assertTrue(asi.snapshot().independentNetworks.getValue("a").valid)
    }

    @Test fun unverifiedAutomaticBitrateIncreaseRollsBackOnTimeoutAndRecordsRestore() {
        val asi = AsiCoordinator()
        fun keepSafetyClear(now: Long) {
            asi.observeMemory(now, false)
            asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, 0.2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        }
        keepSafetyClear(1_000L)
        asi.observeEncodedOutputTick("shared")
        val up = AsiCoordinator.NetworkInput(
            valid = true,
            action = AsiCoordinator.BitrateAction.UP,
            requestedBps = 6_000_000,
            appliedBps = 4_000_000,
            proposedBps = 5_000_000,
            reason = "step up",
            pressure = false,
            healthy = true
        )
        val planUp = asi.updateNetwork(1_000L, up)
        val cmdUp = checkNotNull(planUp.bitrate!!.commandId)
        var applied = 4_000_000
        assertTrue(asi.executeBitrate(1_000L, "shared", cmdUp) { target ->
            applied = target
            true
        })
        assertEquals(5_000_000, applied)
        assertTrue(asi.bitrateRecoveryTrialsSnapshot().containsKey("shared"))

        // Observe sparse inconclusive output (< 5 fps) across the 20s trial window
        for (start in 2_000L..18_000L step 2_000L) {
            asi.observeEncodedOutput("shared", EncoderOutputEvidence.Window(start, start + 2_000L, 4, 40_000L))
        }
        assertEquals(BitrateOutputEffect.State.INCONCLUSIVE, asi.snapshot().bitrateOutputEffects.getValue("shared").state)
        // At 21_000L (20s after submission at 1_000L), trial expires without OUTPUT_CONSISTENT
        keepSafetyClear(21_000L)
        val holdInput = up.copy(
            action = AsiCoordinator.BitrateAction.HOLD,
            appliedBps = applied,
            proposedBps = null,
            reason = "no network change"
        )
        val rollbackPlan = asi.updateNetwork(21_000L, holdInput)
        assertEquals(4_000_000, rollbackPlan.bitrate!!.commandedBps)
        assertTrue(rollbackPlan.bitrate.reason.contains("rollback", ignoreCase = true))
        val rollbackCmd = checkNotNull(rollbackPlan.bitrate.commandId)
        assertTrue(asi.isBitrateTrialRollbackPending("shared"))
        assertTrue(asi.executeBitrate(21_000L, "shared", rollbackCmd) { target ->
            applied = target
            true
        })
        assertEquals(4_000_000, applied)
        assertFalse(asi.bitrateRecoveryTrialsSnapshot().containsKey("shared"))
        assertEquals(4_000_000, asi.snapshot().bitrateRestores.getValue("shared").previousBps)
        assertTrue(asi.snapshot().bitrateRestores.getValue("shared").setterReturned)
    }

    @Test fun consistentPostIncreaseCodecOutputClearsBitrateRecoveryTrial() {
        val asi = AsiCoordinator()
        fun keepSafetyClear(now: Long) {
            asi.observeMemory(now, false)
            asi.observeAudio(now, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(now, 0, now, 0.2f, now)
            asi.updateGroups(now, listOf(AsiCoordinator.GroupInput("shared", 30, 30, 2, false, true)), true)
        }
        keepSafetyClear(1_000L)
        val up = AsiCoordinator.NetworkInput(
            valid = true,
            action = AsiCoordinator.BitrateAction.UP,
            requestedBps = 6_000_000,
            appliedBps = 4_000_000,
            proposedBps = 5_000_000,
            reason = "step up",
            pressure = false,
            healthy = true
        )
        val cmdUp = checkNotNull(asi.updateNetwork(1_000L, up).bitrate!!.commandId)
        var applied = 4_000_000
        assertTrue(asi.executeBitrate(1_000L, "shared", cmdUp) { target ->
            applied = target
            true
        })
        // 12 seconds of in-band 5 Mbps output (1_250_000 bytes per 2s window = 5_000_000 bps)
        for (start in 2_000L..12_000L step 2_000L) {
            asi.observeEncodedOutput("shared", EncoderOutputEvidence.Window(start, start + 2_000L, 60, 1_250_000L))
        }
        assertFalse(asi.bitrateRecoveryTrialsSnapshot().containsKey("shared"))
        keepSafetyClear(25_000L)
        val afterWindow = asi.updateNetwork(
            25_000L,
            up.copy(action = AsiCoordinator.BitrateAction.HOLD, appliedBps = applied, proposedBps = null)
        )
        assertNull(afterWindow.bitrate!!.commandedBps)
        assertEquals(5_000_000, applied)
    }

    @Test fun staleWorkloadCallbackCompletionInvokesRollbackAndRecordsWorkloadRestore() {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        val mailbox = OutputFrameMailbox(2)
        asi.evaluateThermal(0L, 4, 0L, 0.95f, 0L)
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1_000L, true)
        val evaluation = asi.evaluateWorkload(0L, listOf(sample), true)
        var now = 1_000L
        var snap: OutputPacingActuation.Snapshot? = null
        val executed = asi.executeWorkload(
            evaluation = evaluation,
            clock = { now },
            rollback = { snap?.rollback() ?: false }
        ) { accepted ->
            val changes = listOf(
                OutputPacingActuation.Change("a", clock, accepted.plan.groups.getValue("a"), mailbox)
            )
            snap = OutputPacingActuation.snapshot(changes)
            OutputPacingActuation.applyBatch(changes)
            // Advance clock past the 15s command bound before callback returns
            now = 20_000L
        }
        assertFalse(executed)
        // Rollback restored clock to 60 FPS and mailbox to 2 slots
        assertEquals(OutputFramePacing.periodNsFor(60), clock.snapshot().periodNs)
        assertEquals(2, mailbox.pacingLimit())
        val restore = asi.snapshot().workloadRestores.getValue("a")
        assertTrue(restore.restored)
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, asi.snapshot().fpsOutputEffects.getValue("a").state)
    }

}
