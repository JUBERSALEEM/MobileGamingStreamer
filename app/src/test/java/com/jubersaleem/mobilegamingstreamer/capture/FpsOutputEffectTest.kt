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
    @Test fun fortyTwoFpsDoesNotQualifyAsStableSixty() {
        val effects = FpsOutputEffect()
        effects.applied("a", 1, 60, 0)
        for (end in listOf(3_000L, 5_000L, 7_000L)) effects.observe("a", end, window(end, 84))
        assertEquals(FpsOutputEffect.State.INCONCLUSIVE, effects.snapshot().getValue("a").state)
        assertFalse(effects.clearForRecovery("a", 7_000))
        for (end in listOf(9_000L, 11_000L, 13_000L)) effects.observe("a", end, window(end, 108))
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, effects.snapshot().getValue("a").state)
        assertTrue(effects.clearForRecovery("a", 13_000))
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
        val asi = AsiCoordinator(onDecision = { feed.publish(ticket, it) })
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

/** Exercises the real coordinator and the same in-memory render clock used by
 * production. Encoded cadence is injected; it is not real codec/device proof. */
class FpsRecoveryRollbackIntegrationTest {
    private class Rig(private val shared: Boolean = false) {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        val id = if (shared) "shared" else "a"
        val sample = AsiCoordinator.WorkloadSample(id, 60, 1000, false, sharesNetworkEncoder = shared)
        var target = 60
        var forceTarget = 60
        fun tick(time: Long, frames: Long, apply: Boolean = true): AsiCoordinator.WorkloadEvaluation {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, if (time == 0L) 4 else 0, time, if (time == 0L) .95f else .2f, time)
            if (shared) asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "local progress", healthy = true))
            else asi.observeIndependentTransport("a", time, true, false, true)
            val cadence = if (time == 0L) null else EncoderCadenceTracker.Observation(time, 2_000, frames, frames / 2.0)
            val e = asi.evaluateWorkload(time, listOf(sample.copy(encodedCadence = cadence)), true,
                AudioEncodedProgress.State.LOCAL_PROGRESS)
            if (apply) assertTrue(asi.executeWorkload(e, { time }) {
                target = OutputPacingActuation.apply(clock, it.plan.groups.getValue(id))
            })
            if (apply && shared && target != forceTarget) {
                assertTrue(asi.executeSharedForceRender(asi.sessionId, target, forceTarget, { time }) { forceTarget = target })
                assertTrue(asi.reportSharedForceRender(asi.sessionId, target, time, true))
            }
            return e
        }
        fun increase() {
            tick(0, 0)
            assertEquals(15, target)
            for (time in 1_000L..121_000L step 2_000L) tick(time, 30)
            assertEquals(30, target)
        }
    }
    @Test fun unverifiedFpsIncreaseActuallyReturnsClockToPreviousSafeTarget() {
        val r = Rig(); r.increase()
        for (time in 123_000L..139_000L step 2_000L) r.tick(time, 30)
        assertEquals(30, r.target)
        val rollback = r.tick(141_000, 30)
        assertEquals(15, rollback.plan.groups.getValue("a").commandedFps)
        assertEquals(15, r.target)
        assertTrue(rollback.plan.groups.getValue("a").reason.contains("rollback", ignoreCase = true))
        for (time in 143_000L..151_000L step 2_000L) r.tick(time, 30)
        assertEquals(15, r.target) // cooldown; no oscillating immediate retry
    }
    @Test fun consistentPostIncreaseCadenceDoesNotTriggerTimeoutRollback() {
        val r = Rig(); r.increase()
        for (time in 123_000L..145_000L step 2_000L) r.tick(time, 60)
        assertEquals(30, r.target)
    }
    @Test fun retiredSessionCannotExecutePendingRollback() {
        val r = Rig(); r.increase()
        for (time in 123_000L..139_000L step 2_000L) r.tick(time, 30)
        val rollback = r.tick(141_000, 30, apply = false)
        assertEquals(15, rollback.plan.groups.getValue("a").commandedFps)
        r.asi.retire()
        var applied = false
        assertFalse(r.asi.executeWorkload(rollback, { 141_000 }) { applied = true })
        assertFalse(applied)
    }
    @Test fun sharedRollbackAlsoReappliesTheRealForceRenderOwner() {
        val r = Rig(shared = true); r.increase()
        assertEquals(30, r.forceTarget)
        for (time in 123_000L..141_000L step 2_000L) r.tick(time, 30)
        assertEquals(15, r.target)
        assertEquals(15, r.forceTarget)
    }
    @Test fun partialRollbackFailureRequiresConservativeRetry() {
        val r = Rig(); r.increase()
        for (time in 123_000L..139_000L step 2_000L) r.tick(time, 30)
        val rollback = r.tick(141_000, 30, apply = false)
        try {
            r.asi.executeWorkload(rollback, { 141_000 }) {
                r.target = OutputPacingActuation.apply(r.clock, it.plan.groups.getValue("a"))
                throw IllegalStateException("partial owner batch")
            }
            throw AssertionError("expected failure")
        } catch (_: IllegalStateException) { }
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, r.asi.snapshot().fpsOutputEffects.getValue("a").state)
        r.tick(143_000, 30)
        assertEquals(15, r.target)
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, r.asi.snapshot().fpsOutputEffects.getValue("a").state)
    }

    @Test fun oneUnverifiedGroupRollsBackWithoutReducingVerifiedSibling() {
        val asi = AsiCoordinator()
        val clocks = mapOf("a" to OutputFrameClock(60), "b" to OutputFrameClock(60))
        val targets = mutableMapOf("a" to 60, "b" to 60)
        fun tick(time: Long, aFrames: Long, bFrames: Long) {
            asi.observeMemory(time, false); asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, if (time == 0L) 4 else 0, time, if (time == 0L) .95f else .2f, time)
            val samples = listOf("a" to aFrames, "b" to bFrames).map { (id, frames) ->
                asi.observeIndependentTransport(id, time, true, false, true)
                AsiCoordinator.WorkloadSample(id, 60, 1000, false,
                    encodedCadence = if (time == 0L) null else EncoderCadenceTracker.Observation(time, 2_000, frames, frames / 2.0))
            }
            val evaluation = asi.evaluateWorkload(time, samples, true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            assertTrue(asi.executeWorkload(evaluation, { time }) { plan ->
                for (id in clocks.keys) targets[id] = OutputPacingActuation.apply(clocks.getValue(id), plan.plan.groups.getValue(id))
            })
        }
        tick(0, 0, 0)
        for (time in 1_000L..121_000L step 2_000L) tick(time, 30, 30)
        assertEquals(30, targets.getValue("a")); assertEquals(30, targets.getValue("b"))
        for (time in 123_000L..141_000L step 2_000L) tick(time, 30, 60)
        assertEquals(15, targets.getValue("a")); assertEquals(30, targets.getValue("b"))
    }

}
