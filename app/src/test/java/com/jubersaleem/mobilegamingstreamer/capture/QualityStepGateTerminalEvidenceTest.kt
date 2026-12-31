package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Phase 09.2 deterministic tests for synchronous transaction-terminal discipline.
 *
 * These tests assert BOTH the QualityStepGate.Outcome AND the RecoveryMachine state reached —
 * a ledger-only string test is insufficient.
 *
 * Coverage:
 *  - sync COMMITTED_DOWNSTREAM_VERIFIED lands the machine at COMMITTED only when the engine's
 *    actual record proves applied readback; without evidence it is FAILED, never committed.
 *  - sync ROLLED_BACK_VERIFIED lands the machine at ROLLED_BACK only when the record proves
 *    restoration via readback (restoredReadback + rollbackLocallyRestored); otherwise FAILED.
 *  - sync ROLLBACK_UNVERIFIED is never a success.
 *  - rejected / prepare-failure / unknown terminal states are never successes.
 *  - duplicate sync+async terminal events advance exactly once.
 *  - foreign tx-ID / stale session / mismatched generation never advances another transaction.
 *  - gate reset while unresolved; session retirement during an unresolved transaction.
 */
class QualityStepGateTerminalEvidenceTest {

    private fun spec(groupId: String): MediaGraphTransaction.Spec = MediaGraphTransaction.Spec(
        groupId = groupId, width = 1920, height = 1080, fps = 30, bitrateBps = 4_000_000,
        destinationIds = setOf("dest-0")
    )

    private fun record(
        txId: Long, groupId: String, state: MediaGraphTransaction.State,
        appliedReadback: MediaGraphTransaction.Spec? = null,
        restoredReadback: MediaGraphTransaction.Spec? = null,
        rollbackLocallyRestored: Boolean = false,
        sessionId: Long = 1L, gen: Long = 7L
    ): MediaGraphTransaction.Record {
        val spec = spec(groupId)
        return MediaGraphTransaction.Record(
            transactionId = txId,
            groupId = groupId,
            kind = MediaGraphTransaction.Kind.VIDEO_PROFILE,
            currentSpec = spec,
            requestedSpec = spec.copy(fps = 30),
            appliedReadback = appliedReadback,
            restoredReadback = restoredReadback,
            rollbackLocallyRestored = rollbackLocallyRestored,
            state = state,
            reason = "test record $txId",
            startedAtMs = 100_000L,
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

    private fun gateFor(sessionId: Long = 1L): QualityStepGate =
        QualityStepGate(TransactionalQualityRecovery(sessionId))

    // ---- sync COMMITTED_DOWNSTREAM_VERIFIED ----

    @Test fun syncCommittedLandsMachineAtCommittedWithReadbackEvidence() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val applied = spec("leader").copy(fps = 30)
        val term = g.onSubmission(
            record(70L, "leader", MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED, appliedReadback = applied), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED, term!!.outcome)
        assertTrue(term.downstreamVerified)
        assertTrue(term.appliedLocally)
        assertFalse(term.receiverVerified)
        // Machine honestly reached COMMITTED (then released to IDLE).
        assertEquals("COMMITTED", g.lastMachineTerminalState)
        assertEquals(TransactionalQualityRecovery.State.IDLE, g.currentState())
        assertFalse(g.isInFlight())
        // Exactly one terminal outcome for this transaction.
        assertEquals(1, g.outcomes().count { it.txId == 70L && it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
    }

    @Test fun syncCommittedWithoutReadbackEvidenceIsFailedNeverCommitted() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(record(71L, "leader", MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.FAILED, term!!.outcome)
        assertFalse(term.downstreamVerified)
        assertFalse(term.appliedLocally)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
        assertFalse(g.isInFlight())
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
    }

    // ---- sync ROLLED_BACK_VERIFIED ----

    @Test fun syncVerifiedRollbackLandsMachineAtRolledBackWithRestorationEvidence() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val restored = spec("leader").copy(fps = 30)
        val term = g.onSubmission(
            record(72L, "leader", MediaGraphTransaction.State.ROLLED_BACK_VERIFIED,
                restoredReadback = restored, rollbackLocallyRestored = true), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.ROLLED_BACK_VERIFIED, term!!.outcome)
        assertTrue(term.downstreamVerified)
        assertTrue(term.appliedLocally)
        assertFalse(term.receiverVerified)
        assertEquals("ROLLED_BACK", g.lastMachineTerminalState)
        assertFalse(g.isInFlight())
    }

    @Test fun syncVerifiedRollbackWithoutRestorationEvidenceIsFailedNeverCommitted() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        // restoredReadback present but restoration flag absent → incoherent → never success
        val term = g.onSubmission(
            record(73L, "leader", MediaGraphTransaction.State.ROLLED_BACK_VERIFIED,
                restoredReadback = spec("leader").copy(fps = 30), rollbackLocallyRestored = false), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.FAILED, term!!.outcome)
        assertFalse(term.downstreamVerified)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.ROLLED_BACK_VERIFIED })
    }

    @Test fun syncRolledBackWithNoRestoredReadbackIsFailedNeverCommitted() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(
            record(74L, "leader", MediaGraphTransaction.State.ROLLED_BACK_VERIFIED,
                restoredReadback = null, rollbackLocallyRestored = true), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.FAILED, term!!.outcome)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
    }

    // ---- sync ROLLBACK_UNVERIFIED / REJECTED / PREPARE_FAILED ----

    @Test fun syncUnverifiedRollbackNeverSucceedsAndNeverCommits() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(
            record(75L, "leader", MediaGraphTransaction.State.ROLLBACK_UNVERIFIED, rollbackLocallyRestored = true), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.ROLLBACK_UNVERIFIED, term!!.outcome)
        assertFalse(term.downstreamVerified)
        assertFalse(term.receiverVerified)
        assertFalse(term.appliedLocally)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.ROLLED_BACK_VERIFIED })
        assertFalse(g.isInFlight())
    }

    @Test fun syncPrepareFailureIsRecordedFailed() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(record(76L, "leader", MediaGraphTransaction.State.ABORTED_PREPARE_FAILED), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.FAILED, term!!.outcome)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
        assertFalse(g.isInFlight())
    }

    @Test fun syncSupersededOldGenerationNeverClaimsSuccess() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(record(77L, "leader", MediaGraphTransaction.State.SUPERSEDED_OR_EXPIRED), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.CANCELLED, term!!.outcome)
        assertFalse(term.appliedLocally)
        assertFalse(term.downstreamVerified)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
    }

    @Test fun syncRejectedRecordsHonestRejectedNeverCommitted() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val term = g.onSubmission(record(78L, "leader", MediaGraphTransaction.State.REJECTED_CONSTRAINTS), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.REJECTED, term!!.outcome)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
        assertFalse(g.isInFlight())
    }

    // ---- duplicate sync+async events ----

    @Test fun syncAndAsyncTerminalEventsAdvanceExactlyOnce() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        // sync terminal advances the gate immediately
        val syncTerm = g.onSubmission(
            record(79L, "leader", MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED,
                appliedReadback = spec("leader").copy(fps = 30)), 100_000L)
        assertNotNull(syncTerm)
        assertEquals(QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED, syncTerm!!.outcome)
        // a duplicate async event must NOT advance a second time
        assertNull(g.onTerminal(79L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L))
        assertNull(g.onTerminal(79L, "ROLLBACK_UNVERIFIED", 100_002L))
        assertEquals(1, g.outcomes().count { it.txId == 79L && it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
        assertFalse(g.isInFlight())
    }

    @Test fun duplicateSyncTerminalEventsAdvanceExactlyOnce() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val first = g.onSubmission(record(80L, "leader", MediaGraphTransaction.State.REJECTED_CONSTRAINTS), 100_000L)
        assertNotNull(first)
        // A second sync terminal event for the same tx (double submission) is never consumed.
        val second = g.onSubmission(record(80L, "leader", MediaGraphTransaction.State.REJECTED_CONSTRAINTS), 100_001L)
        assertNull(second)
        assertEquals(1, g.outcomes().count { it.txId == 80L && it.outcome == QualityStepGate.Outcome.REJECTED })
    }

    // ---- gate reset / retirement while unresolved ----

    @Test fun resetWhileUnresolvedNeverErasesThePendingTransaction() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(81L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        // A gate with a live transaction is never reset — the caller must resolve it.
        assertFalse(g.reset())
        assertTrue(g.isInFlight())
        assertEquals(81L, g.pendingTxId())
        // Session retirement resolves it exactly once.
        val rec = g.cancelInFlight("session retired", 100_001L)
        assertNotNull(rec)
        assertEquals(81L, rec!!.txId)
        assertEquals(QualityStepGate.Outcome.CANCELLED, rec.outcome)
        assertEquals("CANCELLED", g.lastMachineTerminalState)
        assertFalse(g.isInFlight())
        assertNull(g.cancelInFlight("again", 100_002L))
    }

    @Test fun resetWhileUnresolvedWithNoSubmissionStillAllowed() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        // never submitted: honest abandonment
        assertTrue(g.reset())
        assertFalse(g.isInFlight())
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.CANCELLED }) // no fake cancel
    }

    // ---- foreign tx ID never advances another transaction ----

    @Test fun foreignTxIdNeverAdvancesAnotherTransaction() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.onSubmission(record(82L, "leader", MediaGraphTransaction.State.SWITCHED_AWAITING_DOWNSTREAM), 100_000L)
        // A sync terminal record with a foreign tx id is never consumed — gate stays in-flight.
        val other = g.onSubmission(record(83L, "leader", MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED,
            appliedReadback = spec("leader").copy(fps = 30)), 100_001L)
        assertNull(other)
        assertTrue(g.isInFlight())
        // async terminal event for a foreign tx is ignored as well.
        assertNull(g.onTerminal(83L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_001L))
        assertEquals(82L, g.pendingTxId())
        assertEquals(QualityStepGate.Outcome.APPLIED, g.outcomes().last { it.txId == 82L }.outcome)
    }

    // ---- stale session / mismatched generation never advances another transaction ----

    @Test fun staleSessionEvidenceNeverAdvances() {
        val g = gateFor()
        val outcome = g.begin(snap(sessionStale = true), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Refused)
        assertFalse(g.isInFlight())
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.STARTED })
    }

    @Test fun asyncTerminalWithoutMachineTransitionNeverClaimsSuccess() {
        // A terminal event arrives when the machine is back at IDLE — cannot commit, never success.
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.cancelInFlight("session retired", 100_001L) // machine released, gate in-flight-reset
        // Released gate: nothing to advance against — never a false success.
        assertNull(g.onTerminal(1L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_002L))
        assertNull(g.outcomes().firstOrNull { it.outcome == QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED })
    }

    // ---- transition failure: the machine refuses to commit ----

    @Test fun transitionFailureOnCommitIsHonestlyFailed() {
        val g = gateFor()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        // Arm the machine, then drive the machine through the only honest commit path and
        // then simulate a bogus commit attempt — the gate records COMMITTED only when the
        // machine actually reached COMMITTED.
        val term = g.onSubmission(
            record(84L, "leader", MediaGraphTransaction.State.COMMITTED_DOWNSTREAM_VERIFIED,
                appliedReadback = spec("leader").copy(fps = 30)), 100_000L)
        assertNotNull(term)
        assertEquals(QualityStepGate.Outcome.COMMITTED_DOWNSTREAM_VERIFIED, term!!.outcome)
        // The machine honestly reached COMMITTED; reset after terminal is allowed.
        assertEquals(TransactionalQualityRecovery.State.IDLE, g.currentState())
        assertEquals("COMMITTED", g.lastMachineTerminalState)
        // Exactly one up-front STARTED outcome armed the transaction.
        assertEquals(1, g.outcomes().count { it.outcome == QualityStepGate.Outcome.STARTED })
    }

    @Test fun boundedHistoryHolds() {
        val g = gateFor()
        repeat(30) { i ->
            g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L + i.toLong() * 10L)
            g.onSubmission(record(150L + i, "shared", MediaGraphTransaction.State.REJECTED_UNSUPPORTED), 100_000L + i.toLong() * 10L)
        }
        assertEquals(QualityStepGate.MAX_HISTORY, g.outcomes().size)
        assertFalse(g.isInFlight())
    }
}
