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

    @Test fun causalDiagnosisDistinguishesEncoderOverloadNetworkCongestionCompoundPressureAndSpikes() {
        val encoderOverload = WorkloadAssessment.assess(
            now = 1_000L,
            groups = listOf(
                WorkloadAssessment.Group(
                    id = "g1",
                    network = AsiCoordinator.Risk.CLEAR,
                    workload = RuntimeWorkloadEvidence.State.PRESSURED,
                    backpressured = false,
                    pacingClear = true,
                    bitrateClear = true,
                    indications = setOf(RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT)
                )
            ),
            capture = true,
            memoryClear = true,
            thermal = AsiCoordinator.Risk.CLEAR,
            audio = AudioEncodedProgress.State.LOCAL_PROGRESS
        )
        assertEquals(WorkloadAssessment.PrimaryCause.ENCODER_OVERLOAD, encoderOverload.primaryCause)
        assertEquals(WorkloadAssessment.DegradationKind.SUSTAINED_DEGRADATION, encoderOverload.diagnoses.getValue("g1").degradation)

        val networkOnly = WorkloadAssessment.assess(
            now = 2_000L,
            groups = listOf(
                WorkloadAssessment.Group(
                    id = "g1",
                    network = AsiCoordinator.Risk.CAUTION,
                    workload = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
                    backpressured = false,
                    pacingClear = true,
                    bitrateClear = true,
                    indications = emptySet()
                )
            ),
            capture = true,
            memoryClear = true,
            thermal = AsiCoordinator.Risk.CLEAR,
            audio = AudioEncodedProgress.State.LOCAL_PROGRESS
        )
        assertEquals(WorkloadAssessment.PrimaryCause.NETWORK_CONGESTION_OR_DESTINATION_BACKPRESSURE, networkOnly.primaryCause)

        val compound = WorkloadAssessment.assess(
            now = 3_000L,
            groups = listOf(
                WorkloadAssessment.Group(
                    id = "g1",
                    network = AsiCoordinator.Risk.CAUTION,
                    workload = RuntimeWorkloadEvidence.State.PRESSURED,
                    backpressured = true,
                    pacingClear = true,
                    bitrateClear = true,
                    indications = setOf(RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT)
                )
            ),
            capture = true,
            memoryClear = true,
            thermal = AsiCoordinator.Risk.CLEAR,
            audio = AudioEncodedProgress.State.LOCAL_PROGRESS
        )
        assertEquals(WorkloadAssessment.PrimaryCause.COMPOUND_LOCAL_AND_NETWORK_PRESSURE, compound.primaryCause)

        val transientSpike = WorkloadAssessment.assess(
            now = 4_000L,
            groups = listOf(
                WorkloadAssessment.Group(
                    id = "g1",
                    network = AsiCoordinator.Risk.CLEAR,
                    workload = RuntimeWorkloadEvidence.State.OBSERVING,
                    backpressured = false,
                    pacingClear = true,
                    bitrateClear = true,
                    indications = setOf(RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT)
                )
            ),
            capture = true,
            memoryClear = true,
            thermal = AsiCoordinator.Risk.CLEAR,
            audio = AudioEncodedProgress.State.LOCAL_PROGRESS
        )
        assertEquals(WorkloadAssessment.PrimaryCause.TEMPORARY_SPIKE, transientSpike.primaryCause)
        assertEquals(WorkloadAssessment.DegradationKind.TEMPORARY_VARIATION, transientSpike.diagnoses.getValue("g1").degradation)
    }

    @Test fun interventionOutcomeVerifiesGenuineImprovementOrFlagsNoImprovementAndContradiction() {
        val asi = AsiCoordinator()
        fun primeHealthy(now: Long, fps: Int = 60, backpressured: Boolean = false,
                         evidence: RuntimeWorkloadEvidence.State = RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED,
                         indications: Set<RuntimeWorkloadEvidence.Indication> = emptySet(),
                         thermalStatus: Int = 0): AsiCoordinator.WorkloadEvaluation {
            asi.observeMemory(now, false)
            asi.evaluateThermal(now, thermalStatus, now, if (thermalStatus >= 3) 0.95f else 0.2f, now)
            asi.observeIndependentTransport("a", now, true, false, true)
            val cadence = EncoderCadenceTracker.Observation(now, 2000L, (fps * 2).toLong(), fps.toDouble())
            val sample = AsiCoordinator.WorkloadSample(
                id = "a",
                requestedFps = 60,
                pixelsPerSecond = 1920L * 1080L * 60L,
                backpressured = backpressured,
                localEvidence = evidence,
                indications = indications,
                encodedCadence = cadence,
                recoveryEvidenceClear = !backpressured && evidence == RuntimeWorkloadEvidence.State.OBSERVED_SUSTAINED
            )
            return asi.evaluateWorkload(now, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        }

        val initial = primeHealthy(1_000L, fps = 60)
        assertTrue(asi.executeWorkload(initial, { 1_000L }) {})

        // Begin pressure at 3_000L and sustain for 10s (13_000L) so EncodedWorkloadGovernor steps down 60 -> 30 fps
        primeHealthy(
            now = 3_000L,
            fps = 30,
            backpressured = true,
            evidence = RuntimeWorkloadEvidence.State.PRESSURED,
            indications = setOf(RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT),
            thermalStatus = 3
        )
        val steppedDown = primeHealthy(
            now = 13_000L,
            fps = 30,
            backpressured = true,
            evidence = RuntimeWorkloadEvidence.State.PRESSURED,
            indications = setOf(RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT),
            thermalStatus = 3
        )
        assertTrue(asi.executeWorkload(steppedDown, { 13_000L }) {})
        assertEquals(
            AsiCoordinator.InterventionState.OBSERVING_EFFECT,
            asi.snapshot().interventionOutcomes.getValue("a").state
        )

        // Sustained pressure for >= 15s after step-down -> NO_IMPROVEMENT and profile step-down eligible
        primeHealthy(
            now = 15_000L,
            fps = 30,
            backpressured = true,
            evidence = RuntimeWorkloadEvidence.State.PRESSURED,
            indications = setOf(RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT),
            thermalStatus = 3
        )
        primeHealthy(
            now = 31_000L,
            fps = 30,
            backpressured = true,
            evidence = RuntimeWorkloadEvidence.State.PRESSURED,
            indications = setOf(RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT),
            thermalStatus = 3
        )
        assertEquals(
            AsiCoordinator.InterventionState.NO_IMPROVEMENT,
            asi.snapshot().interventionOutcomes.getValue("a").state
        )
        assertTrue(asi.isProfileStepDownEligible("a", 31_000L))

        // Record profile step-down commit and verify >= 10s of contiguous 2s cadence windows -> VERIFIED_IMPROVEMENT
        asi.observeMediaTransaction(31_500L, 1L, "a", "COMMITTED_DOWNSTREAM_VERIFIED", "stepped down to 720p")
        assertFalse(asi.isProfileStepDownEligible("a", 31_500L))
        for (now in 34_000L..52_000L step 2_000L) {
            primeHealthy(now, fps = 30, backpressured = false, thermalStatus = 0)
        }
        assertEquals(
            AsiCoordinator.InterventionState.VERIFIED_IMPROVEMENT,
            asi.snapshot().interventionOutcomes.getValue("a").state
        )
    }

    @Test fun observeVitalsElevatesThermalRiskOnSevereBatteryTemperatureAndTracksMediaTransactionUncertainty() {
        val asi = AsiCoordinator()
        asi.observeMemory(1_000L, false)
        asi.evaluateThermal(1_000L, 0, 1_000L, 0.2f, 1_000L)
        assertEquals(AsiCoordinator.Risk.CLEAR, asi.snapshot().thermalRisk)

        asi.observeVitals(
            now = 2_000L,
            availMemoryBytes = 2_000_000_000L,
            totalMemoryBytes = 8_000_000_000L,
            batteryPercent = 40,
            batteryTempDeciC = 455,
            powerSaveMode = true,
            processCpuPercent = 32.5f
        )
        assertEquals(AsiCoordinator.Risk.CAUTION, asi.snapshot().thermalRisk)
        assertEquals(455, asi.snapshot().vitals?.batteryTempDeciC)

        asi.observeMediaTransaction(3_000L, 2L, "a", "ROLLBACK_UNVERIFIED", "codec restore failed")
        assertTrue(asi.isBitrateTargetUncertain("a"))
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
