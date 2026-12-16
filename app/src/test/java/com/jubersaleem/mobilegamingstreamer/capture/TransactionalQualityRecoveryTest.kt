package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Transactional quality recovery — state machine fidelity, stale-fence refusal,
 * commit/rollback discipline and single-transaction-in-flight enforcement.
 */
class TransactionalQualityRecoveryTest {

    private fun snap(
        nowMs: Long = 100_000L,
        sessionStale: Boolean = false,
        overall: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        streaming: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        thermal: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK
    ) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L, atMs = nowMs, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = thermal, thermalStatus = 0, headroom = null,
            headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = RuntimePerformanceEvidence.Severity.OK, memoryLow = false,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(streaming, "ok", true),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 100L, null, 1, 1, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = overall,
        reasons = emptyList()
    )

    private fun candidate(direction: TransactionalQualityRecovery.Direction, action: RuntimeAdaptationCoordinator.Action) =
        TransactionalQualityRecovery.Candidate("group_1_720p30", direction, "coordinator-step-down", action)

    private fun txn(@Suppress("UNUSED_PARAMETER") sessionId: Long = 1L,
                    action: RuntimeAdaptationCoordinator.Action = RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN) =
        TransactionalQualityRecovery(1L).apply {
            reset()
            begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, action), snap(), 0L)
            prepare(0L)
            markApplied(0L, 42L)
        }

    @Test fun validCandidateFlowsThroughAllStates() {
        val t = TransactionalQualityRecovery(1L)
        val v1 = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap(), 0L)
        assertTrue(v1.ok)
        assertEquals(TransactionalQualityRecovery.State.VALIDATING, t.currentState())
        val v2 = t.prepare(0L)
        assertTrue(v2.ok)
        assertEquals(TransactionalQualityRecovery.State.PREPARING, t.currentState())
        val v3 = t.markApplied(0L, 42L)
        assertTrue(v3.ok)
        assertEquals(TransactionalQualityRecovery.State.APPLIED, t.currentState())
        val v4 = t.markVerifying(0L)
        assertTrue(v4.ok)
        assertEquals(TransactionalQualityRecovery.State.VERIFYING, t.currentState())
        val v5 = t.commit(0L)
        assertTrue(v5.ok)
        assertEquals(TransactionalQualityRecovery.State.COMMITTED, t.currentState())
    }

    @Test fun criticalTransactionFallsBackToFailureNotCommit() {
        val t = txn()
        val rolled = t.rollback(0L, "downstream stalled")
        assertTrue(rolled.ok)
        assertEquals(TransactionalQualityRecovery.State.ROLLED_BACK, t.currentState())
        // Recovery requires an explicit reset; a terminal machine refuses a fresh begin
        val second = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_UP, RuntimeAdaptationCoordinator.Action.RECOVER), snap(), 0L)
        assertFalse(second.ok)
        // After reset, a fresh transaction is allowed
        t.reset()
        val third = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_UP, RuntimeAdaptationCoordinator.Action.RECOVER), snap(), 0L)
        assertTrue(third.ok)
    }

    @Test fun staleSessionFencesEverything() {
        val t = TransactionalQualityRecovery(1L)
        val v = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap(sessionStale = true), 0L)
        assertFalse(v.ok)
        assertEquals(TransactionalQualityRecovery.State.IDLE, t.currentState())
    }

    @Test fun criticalThermalNeverLetsThrough() {
        val t = TransactionalQualityRecovery(1L)
        val v = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap(thermal = RuntimePerformanceEvidence.Severity.CRITICAL), 0L)
        assertFalse(v.ok)
    }

    @Test fun unknownStreamingEvidenceAbortsTransaction() {
        val t = TransactionalQualityRecovery(1L)
        val v = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap(streaming = RuntimePerformanceEvidence.Severity.UNKNOWN), 0L)
        assertFalse(v.ok)
        assertTrue(v.reason.contains("unknown"))
    }

    @Test fun emergencyActionRefusedWithoutTransaction() {
        val t = TransactionalQualityRecovery(1L)
        val v = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.EMERGENCY), snap(), 0L)
        assertFalse(v.ok)
    }

    @Test fun holdStateNotTransactable() {
        val t = TransactionalQualityRecovery(1L)
        val v = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.HOLD), snap(), 0L)
        assertFalse(v.ok)
    }

    @Test fun singleTransactionInFlightPreventsDoubleTransactions() {
        val t = txn()
        val v = t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap(), 0L)
        assertFalse(v.ok)
        assertTrue(v.reason.contains("in flight"))
    }

    @Test fun validCommitDoesNotRetroactivelyStampAFutureGeneration() {
        val t = txn()
        val v = t.commit(0L)
        assertFalse(v.ok) // not yet verifying
    }

    @Test fun verifyDownstreamThenCommitSucceeds() {
        val t = txn()
        t.markVerifying(0L)
        val v = t.commit(0L)
        assertTrue(v.ok)
        assertEquals(TransactionalQualityRecovery.State.COMMITTED, t.currentState())
    }

    @Test fun rollbackNeverCommits() {
        val t = txn()
        t.markVerifying(0L)
        val v = t.rollback(0L, "downstream verification failed")
        assertTrue(v.ok)
        assertEquals(TransactionalQualityRecovery.State.ROLLED_BACK, t.currentState())
        val commitByDefault = t.commit(0L)
        assertFalse(commitByDefault.ok)
    }

    @Test fun cancelFromValidatingRefusesCommit() {
        val t = TransactionalQualityRecovery(1L)
        t.begin(candidate(TransactionalQualityRecovery.Direction.STEP_DOWN, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap(), 0L)
        val cancelVerdict = t.cancel("caller cancelled")
        assertTrue(cancelVerdict.ok)
        val v = t.commit(0L)
        assertFalse(v.ok)
    }
}
