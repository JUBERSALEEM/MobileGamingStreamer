package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FpsOutputEffectTest {
    private fun window(end: Long, frames: Long, duration: Long = 2_000) =
        EncoderCadenceTracker.Observation(end, duration, frames, frames * 1000.0 / duration)
    @Test fun requiresContinuousPostCommandCodecWindowsAndNeverCallsItCausalProof() {
        val effects = FpsOutputEffect()
        effects.applied("a", 7, 30, 1_000)
        effects.observe("a", 2_000, window(2_000, 60)) // straddles command
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, effects.snapshot().getValue("a").state)
        for (end in listOf(4_000L, 6_000L, 8_000L)) effects.observe("a", end, window(end, 60))
        val measured = effects.snapshot().getValue("a")
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, measured.state)
        assertEquals(30.0, measured.outputFps!!, .001)
        assertTrue(effects.clearForRecovery("a", 8_000))
        assertFalse(effects.clearForRecovery("a", 14_000))
        effects.observe("a", 10_000, window(10_000, 60))
        assertTrue(effects.clearForRecovery("a", 10_000))
    }
    @Test fun excessiveCadenceSparseOutputGapsAndFailuresDoNotAuthorizeRecovery() {
        val effects = FpsOutputEffect()
        effects.applied("a", 1, 15, 0)
        for (end in listOf(3_000L, 5_000L, 7_000L)) effects.observe("a", end, window(end, 60))
        assertEquals(FpsOutputEffect.State.OUTPUT_ABOVE_BAND, effects.snapshot().getValue("a").state)
        assertFalse(effects.clearForRecovery("a", 7_000))
        effects.applied("a", 2, 30, 8_000)
        for (end in listOf(11_000L, 13_000L, 15_000L)) effects.observe("a", end, window(end, 0))
        assertEquals(FpsOutputEffect.State.INCONCLUSIVE, effects.snapshot().getValue("a").state)
        effects.observe("a", 20_000, window(20_000, 60)) // gap resets evidence
        assertEquals(2_000L, effects.snapshot().getValue("a").windowMs)
        effects.failed("a", 3, 15, 21_000)
        effects.observe("a", 24_000, window(24_000, 30))
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, effects.snapshot().getValue("a").state)
        assertFalse(effects.clearForRecovery("a", 24_000))
        effects.retain(emptySet())
        assertTrue(effects.snapshot().isEmpty())
    }
    @Test fun sparsePositiveOutputCannotBeMistakenForAHealthyTargetBand() {
        val effects = FpsOutputEffect()
        effects.applied("a", 1, 30, 0)
        for (end in listOf(3_000L, 5_000L, 7_000L)) effects.observe("a", end, window(end, 1))
        assertEquals(FpsOutputEffect.State.INCONCLUSIVE, effects.snapshot().getValue("a").state)
        assertFalse(effects.clearForRecovery("a", 7_000))
        for (end in listOf(9_000L, 11_000L, 13_000L)) effects.observe("a", end, window(end, 60))
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, effects.snapshot().getValue("a").state)
    }
    @Test fun supersededAndOutOfOrderSamplesCannotSatisfyNewCommand() {
        val effects = FpsOutputEffect()
        effects.applied("a", 1, 15, 1_000)
        effects.applied("a", 2, 30, 5_000)
        effects.observe("a", 7_000, window(6_000, 30))
        effects.observe("a", 7_000, window(8_000, 30)) // future
        assertEquals(2L, effects.snapshot().getValue("a").commandId)
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, effects.snapshot().getValue("a").state)
        for (end in listOf(8_000L, 10_000L, 12_000L)) effects.observe("a", end, window(end, 60))
        effects.observe("a", 12_001, window(10_000, 100)) // duplicate
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, effects.snapshot().getValue("a").state)
    }
}

class FpsEffectCoordinatorIntegrationTest {
    @Test fun returnedPacingWithExcessOutputHoldsRecoveryUntilFreshLocalCadenceIsInBand() {
        var snapshot = AsiControlFeed.Snapshot()
        val feed = AsiControlFeed { snapshot = it }
        val ticket = feed.begin(true)
        val asi = AsiCoordinator { feed.publish(ticket, it) }
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        asi.observeIndependentTransport("a", 0, true, false, true)
        val constrained = asi.evaluateWorkload(0, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertEquals(15, constrained.plan.groups.getValue("a").commandedFps)
        assertTrue(asi.executeWorkload(constrained, { 0 }) {})
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue("a").state)
        fun tick(time: Long, frames: Long) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            asi.observeIndependentTransport("a", time, true, false, true)
            val cadence = EncoderCadenceTracker.Observation(time, 2_000, frames, frames / 2.0)
            val result = asi.evaluateWorkload(time, listOf(sample.copy(encodedCadence = cadence)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(asi.executeWorkload(result, { time }) {})
        }
        for (time in listOf(3_000L, 5_000L, 7_000L)) tick(time, 60)
        assertEquals(FpsOutputEffect.State.OUTPUT_ABOVE_BAND, asi.snapshot().fpsOutputEffects.getValue("a").state)
        assertFalse(asi.snapshot().recoveryEligible)
        val view = AsiControlModel.render(snapshot, 7_000, true)
        assertTrue(view.commands.any { it.value.contains("exceeds") && it.value.contains("recovery held") })
        for (time in listOf(9_000L, 11_000L, 13_000L)) tick(time, 30)
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, asi.snapshot().fpsOutputEffects.getValue("a").state)
        assertTrue(asi.snapshot().recoveryEligible)
        assertTrue(AsiControlModel.render(snapshot, 13_000, true).commands.any { it.value.contains("causal effect and receiver unverified") })
        assertTrue(snapshot.history.any { it.title == "Pacing output" && it.detail.contains("causality") })
        val next = asi.nextSession()
        assertTrue(next.snapshot().fpsOutputEffects.isEmpty())
        assertFalse(asi.evaluateWorkload(14_000, listOf(sample), true).accepted)
    }

    @Test fun successfulRetryRearmsEvidenceEvenWhenRequestedPacingIsUnchanged() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        val first = asi.evaluateWorkload(0, listOf(sample), true)
        try { asi.executeWorkload(first, { 0 }) { throw IllegalStateException() } } catch (_: IllegalStateException) { }
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, asi.snapshot().fpsOutputEffects.getValue("a").state)
        val retry = asi.evaluateWorkload(1, listOf(sample), true)
        assertTrue(asi.executeWorkload(retry, { 1 }) {})
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue("a").state)
    }

    @Test fun throwingOwnerCallbackIsRecordedAsUnknownNotApplied() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        val plan = asi.evaluateWorkload(0, listOf(sample), true)
        try {
            asi.executeWorkload(plan, { 0 }) { throw IllegalStateException("partial") }
            throw AssertionError("exception must propagate")
        } catch (_: IllegalStateException) { }
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, asi.snapshot().fpsOutputEffects.getValue("a").state)
        assertFalse(asi.snapshot().recoveryEligible)
    }
}

class FpsEffectExecutionRaceTest {
    @Test fun outputProofThatExpiresBetweenProposalAndExecutionCannotAuthorizeRecovery() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("a", 60, 1000, false)
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        val first = asi.evaluateWorkload(0, listOf(sample), true)
        assertTrue(asi.executeWorkload(first, { 0 }) {})
        var recovery: AsiCoordinator.WorkloadEvaluation? = null
        for (time in 1_000L..121_000L step 2_000L) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            asi.observeIndependentTransport("a", time, true, false, true)
            val cadence = EncoderCadenceTracker.Observation(time, 2_000, 30, 15.0)
            val next = asi.evaluateWorkload(time, listOf(sample.copy(encodedCadence = cadence)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            if (time == 121_000L) recovery = next else assertTrue(asi.executeWorkload(next, { time }) {})
        }
        assertEquals(30, recovery!!.plan.groups.getValue("a").commandedFps)
        var called = false
        assertFalse(asi.executeWorkload(recovery!!, { 127_000 }) { called = true })
        assertFalse(called)
    }
}

class SharedForceRenderEffectIntegrationTest {
    @Test fun freshPreApplicationProofAllowsSharedForceRenderIncreaseWithoutWaitingOnItself() {
        val asi = AsiCoordinator()
        val sample = AsiCoordinator.WorkloadSample("shared", 60, 1000, false, sharesNetworkEncoder = true, hasMailbox = false)
        asi.observeMemory(0, false); asi.observeAudio(0, AudioEncodedProgress.State.LOCAL_PROGRESS)
        asi.evaluateThermal(0, 4, 0, .95f, 0)
        val first = asi.evaluateWorkload(0, listOf(sample), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
        assertTrue(asi.executeWorkload(first, { 0 }) {})
        for (time in 1_000L..121_000L step 2_000L) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "healthy", healthy = true))
            val cadence = EncoderCadenceTracker.Observation(time, 2_000, 30, 15.0)
            val evaluation = asi.evaluateWorkload(time, listOf(sample.copy(encodedCadence = cadence)), true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(asi.executeWorkload(evaluation, { time }) {})
            if (time == 121_000L) {
                assertEquals(30, evaluation.plan.groups.getValue("shared").commandedFps)
                assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue("shared").state)
                var called = false
                assertTrue(asi.executeSharedForceRender(asi.sessionId, 30, 15, { time }) { called = true })
                assertTrue(called)
                assertFalse(asi.executeSharedForceRender(asi.sessionId, 30, 15, { time + 6_000 }) {})
            }
        }
    }
}
