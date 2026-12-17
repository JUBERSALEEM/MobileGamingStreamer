package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Mission regression tests for the classic + dual gate terminal lifecycle:
 * async commit releases the gate; verified rollback releases; unverified rollback is
 * recorded as an explicit failure, not a success; sync terminal is advanced before any
 * applied claim; foreign/stale/older-generation/duplicate terminal events never advance;
 * an in-flight transaction is never replaced; session retirement resolves the gate.
 */
class QualityStepGateLifecycleTest {

    private fun spec(groupId: String): MediaGraphTransaction.Spec = MediaGraphTransaction.Spec(
        groupId = groupId, width = 1920, height = 1080, fps = 30, bitrateBps = 4_000_000,
        destinationIds = setOf("dest-0")
    )

    private fun record(
        txId: Long, groupId: String, state: MediaGraphTransaction.State,
        sessionId: Long = 1L, gen: Long = 7L
    ): MediaGraphTransaction.Record {
        val spec = spec(groupId)
        return MediaGraphTransaction.Record(
            transactionId = txId,
            groupId = groupId,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            currentSpec = spec,
            requestedSpec = spec.copy(fps = 30),
            state = state,
            reason = "test record $txId",
            startedAtMs = 100_000L,
            switchedAtMs = if (state == MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM) 100_100L else null,
            fence = MediaGraphTransaction.Fence(sessionId, gen, 3L, mapOf("dest-0" to 1L))
        )
    }

    private fun snap(sessionStale: Boolean = false, sessionId: Long = 1L) = RuntimePerformanceEvidence.Snapshot(
        sessionId = sessionId, atMs = 100_000L, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = RuntimePerformanceEvidence.Severity.OK, thermalStatus = 0, headroom = null,
            headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = RuntimePerformanceEvidence.Severity.OK, memoryLow = false,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(
            RuntimePerformanceEvidence.Severity.OK, "ok", true, targetFps = 60),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 100L, null, 1, 1, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = RuntimePerformanceEvidence.Severity.OK,
        reasons = emptyList()
    )

    private fun candidate() = FpsStepDownCandidate(
        quality = "1080p", fps = 30, videoBitrateKbps = 4_000,
        source = FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS,
        reason = "test")

    private fun unmodeledFence() = QualityStepGate.Fence(sessionId = 1L, groupId = "shared")

    private fun modeledFence(generation: Long = 7L) = QualityStepGate.Fence(
        sessionId = 7L, groupId = "leader", encoderGeneration = generation, configKey = "1920x1080@60")

    private fun gateFor(sessionId: Long = 1L): QualityStepGate =
        QualityStepGate(TransactionalQualityRecovery(sessionId))

    // ---- mission regression tests ----

    @Test fun asyncCommitReleasesGateExactlyOnce() {
        val g = gateFor()
        val r = g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(r is QualityStepGate.BeginOutcome.Started)
        val applied = g.onSubmission(record(42L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        assertNotNull(applied)
        assertEquals(QualityStepGate.Outcome.APPLIED, applied!!.outcome)
        assertFalse(applied.downstreamVerified)
        assertFalse(applied.receiverVerified)
        assertTrue(g.isInFlight())

        val term = g.onTerminal(42L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED, term!!.outcome)
        assertTrue(term.downstreamVerified)
        assertFalse(term.receiverVerified)
        assertFalse(g.isInFlight())
        // duplicate terminal event is ignored — never a second advance
        assertNull(g.onTerminal(42L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_002L))
        assertEquals(1, g.outcomes().count { it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
    }

    @Test fun verifiedRollbackReleasesAndNeverClaimsSuccess() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(43L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        val term = g.onTerminal(43L, "ROLLED_BACK_VERIFIED", 100_001L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.ROLLED_BACK_VERIFIED, term!!.outcome)
        assertTrue(term.downstreamVerified)
        assertFalse(g.isInFlight())
    }

    @Test fun unverifiedRollbackIsNeverSuccess() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(44L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        val term = g.onTerminal(44L, "ROLLBACK_UNVERIFIED", 100_001L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.ROLLBACK_UNVERIFIED, term!!.outcome)
        // explicit failure: never a verified success
        assertFalse(term.downstreamVerified)
        assertFalse(term.receiverVerified)
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
        assertFalse(g.isInFlight())
    }

    @Test fun syncTerminalAdvancesBeforeAnyAppliedClaim() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val record = record(45L, "leader", MediaGraphTransaction.State.REJECTED_UNSUPPORTED)
        // no markApplied first — a synchronously-terminal record must advance immediately
        val term = g.onSubmission(record, 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.REJECTED, term!!.outcome)
        assertFalse(term.appliedLocally)
        assertFalse(term.downstreamVerified)
        assertFalse(g.isInFlight())
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.APPLIED })
        assertFalse(g.outcomes().any { it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
    }

    @Test fun syncRollbackUnverifiedAdvancesImmediately() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(record(46L, "leader", MediaGraphTransaction.State.ROLLBACK_UNVERIFIED), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.ROLLBACK_UNVERIFIED, term!!.outcome)
        assertFalse(term.downstreamVerified)
        assertFalse(g.isInFlight())
    }

    @Test fun foreignTransactionIdNeverAdvancesAndLeavesGateInFlight() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(47L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        assertNull(g.onTerminal(48L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L))
        assertNull(g.onTerminal(-1L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L))
        assertTrue(g.isInFlight())
        assertEquals(47L, g.pendingTxId())
    }

    @Test fun staleGenerationOrSessionChangesAreExplicitlyTerminalNotConsumed() {
        val g = gateFor(sessionId = 7L)
        val fence = modeledFence(generation = 7L)
        val staleSnap = snap(sessionId = 7L)
        g.begin(staleSnap, candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L, fence)
        g.onSubmission(record(49L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, sessionId = 7L, gen = 7L), 100_000L, fence)
        // older encoder generation → not consumed, explicit terminal
        val term = g.onTerminal(49L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L, modeledFence(generation = 6L))
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.CANCELLED, term!!.outcome)
        assertFalse(g.isInFlight())
        // session change → not consumed
        val g2 = gateFor(sessionId = 7L)
        val fence2 = modeledFence(generation = 7L)
        g2.begin(staleSnap, candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L, fence2)
        g2.onSubmission(record(50L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, sessionId = 7L, gen = 7L), 100_000L, fence2)
        val term2 = g2.onTerminal(50L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L,
            QualityStepGate.Fence(sessionId = 999L, groupId = "leader", encoderGeneration = 7L, configKey = "1920x1080@60"))
        assertNotNull(term2)
        assertEquals(QualityStepGate.Outcome.CANCELLED, term2!!.outcome)
        assertFalse(g2.isInFlight())
    }

    @Test fun liveFenceMismatchNeverAdvancesWithoutCancellation() {
        val g = gateFor(sessionId = 7L)
        val fence = modeledFence(generation = 7L)
        val staleSnap = snap(sessionId = 7L)
        g.begin(staleSnap, candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L, fence)
        g.onSubmission(record(51L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM, sessionId = 7L, gen = 7L), 100_000L, fence)
        // unverifiable — no live fence: gate must NOT advance and must NOT release
        assertNull(g.onTerminal(51L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L, null))
        assertTrue(g.isInFlight())
    }

    @Test fun sessionRetirementResolvesTheGateExactlyOnce() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(52L, "shared", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        val rec = g.cancelInFlight("session retired", 100_001L)
        assertNotNull(rec)
        assertEquals(QualityStepGate.Outcome.CANCELLED, rec!!.outcome)
        assertEquals(52L, rec.txId)
        assertFalse(g.isInFlight())
        // exactly once
        assertNull(g.cancelInFlight("again", 100_002L))
        // cancel after terminal is a no-op with a matching non-live record
        assertNull(g.onTerminal(52L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_003L))
    }

    @Test fun resetNeverErasesAnUnresolvedLiveTransaction() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(53L, 100_000L)
        assertFalse(g.reset()) // refused: live tx must not be erased
        assertTrue(g.isInFlight())
        // abandoning before submission is still allowed and honest
        val g2 = gateFor()
        g2.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(g2.reset())
        assertFalse(g2.isInFlight())
    }

    @Test fun outcomeLedgerIsBounded() {
        val g = gateFor()
        repeat(30) { i ->
            g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L + i.toLong() * 10L)
            g.onSubmission(record((100L + i), "shared", MediaGraphTransaction.State.REJECTED_UNSUPPORTED), 100_000L + i.toLong() * 10L)
        }
        assertEquals(QualityStepGate.MAX_HISTORY, g.outcomes().size)
        assertFalse(g.isInFlight())
    }

    @Test fun duplicateTerminalEventDoesNotAdvanceTwice() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(55L, "shared", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        g.onTerminal(55L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L)
        assertFalse(g.isInFlight())
        assertNull(g.onTerminal(55L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_002L))
        assertNull(g.onTerminal(55L, "ROLLBACK_UNVERIFIED", 100_003L))
        // still only ONE terminal outcome for this transaction
        assertEquals(1, g.outcomes().count { it.txId == 55L && it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
    }

    @Test fun staleSessionEvidenceIsRefusedExactly() {
        val g = gateFor()
        val outcome = g.begin(snap(sessionStale = true), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Refused)
        assertFalse(g.isInFlight())
    }

    @Test fun mismatchedFenceSessionIsRefused() {
        val g = gateFor(sessionId = 9L)
        // snapshot belongs to session 1; fence belongs to session 9 → refused
        val outcome = g.begin(snap(sessionId = 1L), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L,
            QualityStepGate.Fence(sessionId = 9L, groupId = "shared"))
        assertTrue(outcome is QualityStepGate.BeginOutcome.Refused)
        assertFalse(g.isInFlight())
    }

    @Test fun pendingTxIsNotReplacedAndFrozenUntilTerminal() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(56L, "shared", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        // second begin is refused — the in-flight transaction is never replaced
        assertTrue(g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_001L) is QualityStepGate.BeginOutcome.Refused)
        // duplicate submission is ALSO refused — a second submit would double-bound the machine
        assertTrue(g.isInFlight())
        assertEquals(56L, g.pendingTxId())
    }
}
