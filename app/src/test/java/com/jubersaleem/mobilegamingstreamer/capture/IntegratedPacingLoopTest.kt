package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deterministic local integration of production coordinator, counter diagnosis,
 * clock and mailbox. Synthetic codec windows are not Android or receiver proof. */
class IntegratedPacingLoopTest {
    private fun pacingPlan(fps: Int, slots: Int) = AsiCoordinator.GroupPlan(60, fps, fps, slots, slots, "test")

    @Test fun realBatchRestoresBothOwnerControlsAfterPartialFailure() {
        val a = OutputFrameClock(60); val b = OutputFrameClock(60)
        val ma = OutputFrameMailbox(); val mb = OutputFrameMailbox()
        a.take(1_000_000_000, true); b.take(2_000_000_000, true)
        val oldA = a.snapshot(); val oldB = b.snapshot()
        val changes = listOf(OutputPacingActuation.Change("a", a, pacingPlan(30, 1), ma),
            OutputPacingActuation.Change("b", b, pacingPlan(45, 1), mb))
        try {
            OutputPacingActuation.applyBatch(changes) { if (it == 0) throw IllegalStateException("injected failure") }
            throw AssertionError("expected failure")
        } catch (failure: OutputPacingActuation.Failed) { assertTrue(failure.rollbackVerified) }
        assertEquals(oldA, a.snapshot()); assertEquals(oldB, b.snapshot())
        assertEquals(2, ma.pacingLimit()); assertEquals(2, mb.pacingLimit())
        assertEquals(mapOf("a" to 30, "b" to 45), OutputPacingActuation.applyBatch(changes))
        assertEquals(OutputFramePacing.periodNsFor(30), a.snapshot().periodNs)
        assertEquals(OutputFramePacing.periodNsFor(45), b.snapshot().periodNs)
        assertEquals(1, ma.pacingLimit()); assertEquals(1, mb.pacingLimit())
    }

    @Test fun retiredMailboxDuringBatchRestoresSiblingAndReportsUnverifiedRollback() {
        val a = OutputFrameClock(60); val b = OutputFrameClock(60)
        val ma = OutputFrameMailbox(); val mb = OutputFrameMailbox()
        val oldA = a.snapshot(); val oldB = b.snapshot()
        val changes = listOf(OutputPacingActuation.Change("a", a, pacingPlan(30, 1), ma),
            OutputPacingActuation.Change("b", b, pacingPlan(30, 1), mb))
        try {
            OutputPacingActuation.applyBatch(changes) { if (it == 0) mb.close() }
            throw AssertionError("expected failure")
        } catch (failure: OutputPacingActuation.Failed) { assertFalse(failure.rollbackVerified) }
        assertEquals(oldA, a.snapshot()); assertEquals(oldB, b.snapshot())
        assertEquals(2, ma.pacingLimit()); assertEquals(null, mb.pacingLimit())
    }

    @Test fun batchRejectsAliasedOwnersAndInvalidPlansBeforeMutation() {
        val clock = OutputFrameClock(60); val mailbox = OutputFrameMailbox(); val old = clock.snapshot()
        val first = OutputPacingActuation.Change("a", clock, pacingPlan(30, 1), mailbox)
        for (changes in listOf(listOf(first, first.copy(id = "b")), listOf(first, first.copy(id = "b", clock = OutputFrameClock(60))),
            listOf(first, OutputPacingActuation.Change("b", OutputFrameClock(60), pacingPlan(0, 1))))) {
            try { OutputPacingActuation.applyBatch(changes); throw AssertionError("expected rejection") }
            catch (_: IllegalArgumentException) { }
            assertEquals(old, clock.snapshot()); assertEquals(2, mailbox.pacingLimit())
        }
    }

    @Test fun diagnosticStageMustRemainConsistentBeforeItIsReported() {
        val evidence = RuntimeWorkloadEvidence()
        evidence.sample(0, 30, RuntimeWorkloadEvidence.Counts(0, 0, 0, 0), true)
        val first = evidence.sample(2_000, 30, RuntimeWorkloadEvidence.Counts(60, 0, 0, 0), true)
        assertTrue(first.indications.isEmpty())
        val second = evidence.sample(4_000, 30, RuntimeWorkloadEvidence.Counts(120, 60, 0, 0), true)
        assertTrue(second.indications.isEmpty())
        val third = evidence.sample(6_000, 30, RuntimeWorkloadEvidence.Counts(180, 120, 0, 0), true)
        assertTrue(third.pressured) // pressure is still real; the specific stage is not yet stable
        assertTrue(third.indications.isEmpty())
        val fourth = evidence.sample(8_000, 30, RuntimeWorkloadEvidence.Counts(240, 180, 0, 0), true)
        assertEquals(setOf(RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT), fourth.indications)
    }

    @Test fun sharedAndIndependentRoutesUseProductionPacingOwnersAndIsolateSibling() {
        runPressureLoop(shared = true)
        runPressureLoop(shared = false)
    }
    private fun runPressureLoop(shared: Boolean) {
        val asi = AsiCoordinator()
        val group = if (shared) "shared" else "a"
        val clock = OutputFrameClock(60)
        val mailbox = if (shared) null else OutputFrameMailbox()
        val siblingClock = OutputFrameClock(60)
        val observer = RuntimeWorkloadEvidence()
        var applied = 60
        var injectedFailure = false
        for (time in 0L..18_000L step 2_000) {
            asi.observeMemory(time, false); asi.evaluateThermal(time, 0, time, .2f, time)
            if (shared) asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "local progress", healthy = true))
            else {
                asi.observeIndependentTransport("a", time, true, false, true)
                asi.observeIndependentTransport("b", time, true, false, true)
            }
            val counts = RuntimeWorkloadEvidence.Counts(time * 60 / 1000, 0, 0, 0)
            val measured = observer.sample(time, 60, counts, true, directToCodec = !shared)
            val samples = mutableListOf(AsiCoordinator.WorkloadSample(group, 60, 1920L * 1080 * 60,
                measured.pressured, sharesNetworkEncoder = shared, hasMailbox = !shared,
                localEvidence = measured.state, appliedFps = applied, indications = measured.indications))
            if (!shared) samples += AsiCoordinator.WorkloadSample("b", 60, 1920L * 1080 * 60, false,
                localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)
            val evaluation = asi.evaluateWorkload(time, samples, true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            if (measured.pressured) {
                assertTrue(evaluation.plan.workloadAssessment.reasons.any { it.contains("handoff deficit") })
                val ui = AsiControlModel.render(AsiControlFeed.Snapshot(evaluation.plan), time, true)
                assertTrue(ui.workload.any { it.value.contains("handoff deficit") && it.value.contains("not causation") })
            }
            if (!injectedFailure && evaluation.plan.groups.getValue(group).commandedFps < 60) {
                try {
                    asi.executeWorkload(evaluation, { time }) { throw IllegalStateException("injected owner failure") }
                    throw AssertionError("expected actuator failure")
                } catch (_: IllegalStateException) { }
                assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, asi.snapshot().fpsOutputEffects.getValue(group).state)
                assertEquals(60, applied)
                injectedFailure = true
            } else assertTrue(asi.executeWorkload(evaluation, { time }) { accepted ->
                applied = OutputPacingActuation.apply(clock, accepted.plan.groups.getValue(group), mailbox)
                if (!shared) OutputPacingActuation.apply(siblingClock, accepted.plan.groups.getValue("b"))
            })
        }
        assertTrue(injectedFailure)
        assertEquals(30, applied)
        fun frames(c: OutputFrameClock): Int = (0..120).count { c.take(1_000_000_000L + it * 8_333_333L, true) }
        val adapted = frames(clock)
        val healthy = frames(siblingClock)
        assertTrue(adapted in 29..32)
        assertTrue(healthy in 59..62)
        if (mailbox != null) {
            val lease = checkNotNull(mailbox.acquire())
            assertTrue(mailbox.acquire() == null)
            mailbox.abandon(lease)
        }
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue(group).state)
        var sawContradiction = false
        var sawConsistent = false
        var sawRecovery = false
        for (time in 20_000L..150_000L step 2_000) {
            asi.observeMemory(time, false); asi.evaluateThermal(time, 0, time, .2f, time)
            if (shared) asi.updateNetwork(time, AsiCoordinator.NetworkInput(true, AsiCoordinator.BitrateAction.HOLD,
                4_000_000, 4_000_000, null, "local progress", healthy = true))
            else {
                asi.observeIndependentTransport("a", time, true, false, true)
                asi.observeIndependentTransport("b", time, true, false, true)
            }
            // Deliberately contradictory output first, then fresh windows at
            // the current actuator target. This is synthetic codec evidence.
            val outputFps = if (time <= 26_000) 60 else applied
            val cadence = EncoderCadenceTracker.Observation(time, 2_000, outputFps * 2L, outputFps.toDouble())
            val groups = mutableListOf(AsiCoordinator.WorkloadSample(group, 60, 1920L * 1080 * 60,
                false, sharesNetworkEncoder = shared, hasMailbox = !shared, encodedCadence = cadence,
                localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS, appliedFps = applied))
            if (!shared) groups += AsiCoordinator.WorkloadSample("b", 60, 1920L * 1080 * 60, false,
                localEvidence = RuntimeWorkloadEvidence.State.LOCAL_PROGRESS)
            val evaluation = asi.evaluateWorkload(time, groups, true, AudioEncodedProgress.State.LOCAL_PROGRESS)
            when (evaluation.plan.fpsOutputEffects[group]?.state) {
                FpsOutputEffect.State.OUTPUT_ABOVE_BAND -> { sawContradiction = true; assertEquals(30, evaluation.plan.groups.getValue(group).commandedFps) }
                FpsOutputEffect.State.OUTPUT_WITHIN_BAND -> sawConsistent = true
                else -> Unit
            }
            assertTrue(asi.executeWorkload(evaluation, { time }) { accepted ->
                applied = OutputPacingActuation.apply(clock, accepted.plan.groups.getValue(group), mailbox)
                if (!shared) OutputPacingActuation.apply(siblingClock, accepted.plan.groups.getValue("b"))
            })
            if (applied == 45) sawRecovery = true
        }
        assertTrue(sawContradiction)
        assertTrue(sawConsistent)
        assertTrue(sawRecovery)
        assertEquals(45, applied)
        assertEquals(FpsOutputEffect.State.OUTPUT_WITHIN_BAND, asi.snapshot().fpsOutputEffects.getValue(group).state)
    }
    @Test fun partialPacingFailureCannotRestoreFromAnOutdatedAppliedBaseline() {
        val asi = AsiCoordinator()
        val clock = OutputFrameClock(60)
        val mailbox = OutputFrameMailbox()
        var applied = 60
        fun prepare(time: Long) {
            asi.observeMemory(time, false)
            asi.observeAudio(time, AudioEncodedProgress.State.LOCAL_PROGRESS)
            asi.evaluateThermal(time, 0, time, .2f, time)
            asi.observeIndependentTransport("a", time, true, false, true)
        }
        fun plan(time: Long, proposed: Int, slots: Int): AsiCoordinator.WorkloadEvaluation {
            prepare(time)
            val input = AsiCoordinator.GroupInput("a", 60, proposed, slots, false)
            return AsiCoordinator.WorkloadEvaluation(asi.updateGroups(time, listOf(input), true), emptyMap())
        }
        val baseline = plan(1, 60, 2)
        assertTrue(asi.executeWorkload(baseline, { 1 }) { applied = OutputPacingActuation.apply(clock, it.plan.groups.getValue("a"), mailbox) })
        val down = plan(2, 30, 1)
        try {
            asi.executeWorkload(down, { 2 }) {
                applied = OutputPacingActuation.apply(clock, it.plan.groups.getValue("a"), mailbox)
                throw IllegalStateException("partial owner operation")
            }
        } catch (_: IllegalStateException) { }
        assertEquals(30, applied)
        val premature = plan(3, 60, 2)
        assertEquals(30, premature.plan.groups.getValue("a").commandedFps)
        assertEquals(1, premature.plan.groups.getValue("a").commandedSlots)
        assertTrue(premature.plan.groups.getValue("a").reason.contains("reapplication"))
        val forged = premature.copy(plan = premature.plan.copy(groups = mapOf("a" to
            premature.plan.groups.getValue("a").copy(commandedFps = 45, commandedSlots = 2))))
        var invoked = false
        assertFalse(asi.executeWorkload(forged, { 3 }) { invoked = true })
        assertFalse(invoked)
        assertEquals(FpsOutputEffect.State.APPLICATION_FAILED, asi.snapshot().fpsOutputEffects.getValue("a").state)
        // The production owner can reapply the conservative plan on the next
        // tick without a user edit; success still awaits codec observations.
        assertTrue(asi.executeWorkload(premature, { 3 }) { applied = OutputPacingActuation.apply(clock, it.plan.groups.getValue("a"), mailbox) })
        assertEquals(30, applied)
        assertEquals(FpsOutputEffect.State.AWAITING_OUTPUT, asi.snapshot().fpsOutputEffects.getValue("a").state)
    }

}
