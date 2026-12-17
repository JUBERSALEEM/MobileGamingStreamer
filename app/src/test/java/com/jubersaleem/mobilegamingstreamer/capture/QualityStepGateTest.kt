package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Quality-step submission gate — one in flight, session-fenced, terminal-once,
 * never claims success that was not verified.
 */
class QualityStepGateTest {

    private fun snap(sessionStale: Boolean = false, focusUnknown: Boolean = false) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L, atMs = 100_000L, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = RuntimePerformanceEvidence.Severity.OK, thermalStatus = 0, headroom = null,
            headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = RuntimePerformanceEvidence.Severity.OK, memoryLow = false,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(
            if (focusUnknown) RuntimePerformanceEvidence.Severity.UNKNOWN else RuntimePerformanceEvidence.Severity.OK, "ok", true,
            targetFps = 60),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 100L, null, 1, 1, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = if (sessionStale) RuntimePerformanceEvidence.Severity.UNKNOWN else RuntimePerformanceEvidence.Severity.OK,
        reasons = emptyList()
    )

    private fun candidate(quality: String = "1080p", fps: Int = 30) = FpsStepDownCandidate(
        quality = quality, fps = fps, videoBitrateKbps = 4_000,
        source = FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS,
        reason = "test")

    private fun gate() = QualityStepGate(TransactionalQualityRecovery(1L))

    @Test fun beginsAndMarksAppliedWithRealTransactionId() {
        val g = gate()
        val outcome = g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Started)
        g.markApplied(42L, 100_000L)
        assertTrue(g.isInFlight())
    }

    @Test fun secondBeginWhileInFlightIsRefused() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        val second = g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(second is QualityStepGate.BeginOutcome.Refused)
    }

    @Test fun staleSessionEvidenceIsRefused() {
        val g = gate()
        val outcome = g.begin(snap(sessionStale = true), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Refused)
    }

    @Test fun unknownEncoderEvidenceIsRefused() {
        val g = gate()
        val outcome = g.begin(snap(focusUnknown = true), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Refused)
    }

    @Test fun emergencyActionIsRefusedEvenWithHealthyEvidence() {
        val g = gate()
        val outcome = g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.EMERGENCY, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Refused)
    }

    @Test fun markAppliedIgnoresNegativeId() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(-1L, 100_000L)
        // Still in VALIDATING/PREPARING — a negative id is never a real transaction
        assertTrue(g.isInFlight())
    }

    @Test fun committedTransactionCommitsAndResetsExactlyOnce() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(42L, 100_000L)
        g.onTerminal(42L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_000L)
        assertFalse(g.isInFlight())
        // duplicate terminal is a no-op
        g.onTerminal(42L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_000L)
    }

    @Test fun rolledBackTransactionRollsBackAndResets() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(42L, 100_000L)
        g.onTerminal(42L, "ROLLED_BACK_VERIFIED", 100_000L)
        assertFalse(g.isInFlight())
    }

    @Test fun rollbackUnverifiedRollsBackAndResets() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(42L, 100_000L)
        g.onTerminal(42L, "ROLLBACK_UNVERIFIED", 100_000L)
        assertFalse(g.isInFlight())
    }

    @Test fun rejectedTransactionCancelsAndResets() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(42L, 100_000L)
        g.onTerminal(42L, "REJECTED_UNSUPPORTED", 100_000L)
        assertFalse(g.isInFlight())
    }

    @Test fun foreignTransactionIdIsNeverCommitted() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.markApplied(42L, 100_000L)
        g.onTerminal(43L, "COMMITTED_DOWNSTREAM_VERIFIED", 100_000L) // unknown id — ignored
        assertTrue(g.isInFlight())
    }

    @Test fun resetReturnsGateToIdle() {
        val g = gate()
        g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        g.reset()
        assertFalse(g.isInFlight())
        // a fresh step may begin
        val outcome = g.begin(snap(), candidate(), RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, 100_000L)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Started)
    }
}
