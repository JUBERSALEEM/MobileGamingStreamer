package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Production-facing integration coverage for the Phase 09 Smart Auto surfaces:
 * the loop/bridge/gates composed the way RtmpBroadcastService and the dual-engine
 * heartbeat use them. This is the honest production-facing spine — every case
 * drives the SAME pure components (SmartAutoLoop + RuntimeAdaptationBridge +
 * multicasts/multistream health + FpsStepDownCandidate + QualityStepGate over
 * TransactionalQualityRecovery) and never substitutes a mock.
 *
 * NOTE (honest boundary): RtmpBroadcastService and the live DualOutputEngine are
 * Android-shell-bound (GL/RTMP) and cannot be instantiated in the JVM harness;
 * the heartbeat's integration is exercised through its pure components exactly
 * as it wires them. Android compile status is separate and NOT claimed.
 */
class Phase09IntegrationTest {

    private val now = 1_000_000L

    private fun healthyInputs(sessionStale: Boolean = false) = RuntimeAdaptationBridge.Inputs().apply {
        thermalStatus = 0; thermalStatusAtMs = now
        cpuPercent = 10.0; cpuAtMs = now
        memoryLow = false; memoryAtMs = now
        availMemoryBytes = 3_000_000_000L; totalMemoryBytes = 4_000_000_000L
        measuredFps = 58; measuredAtMs = now; windowMs = 2_000L; configKey = "1920x1080@60"; encoderGeneration = 7L; targetFps = 60
        networkKbps = 800_000L; networkAtMs = now
        audioState = AudioEncodedProgress.State.LOCAL_PROGRESS; audioAtMs = now
        previewLimited = false; previewFps = 30; previewAtMs = now
        groupCount = 1; destinationCount = 1; freshHealthyCount = 1; configuredPixelsPerSecond = 124_416_000L
        freshMeasuredPixelsPerSecond = 124_416_000L; multistreamHasEvidence = true; multistreamMeasuredAtMs = now
        transactionInFlight = false; transactionUpdatedAtMs = now
        batteryPercent = 80; batteryAtMs = now; powerSaveMode = false
    }

    private fun freshInputs(nowMs: Long) = RuntimeAdaptationBridge.Inputs().apply {
        thermalStatus = 0; thermalStatusAtMs = nowMs
        cpuPercent = 10.0; cpuAtMs = nowMs
        memoryLow = false; memoryAtMs = nowMs
        availMemoryBytes = 3_000_000_000L; totalMemoryBytes = 4_000_000_000L
        measuredFps = 58; measuredAtMs = nowMs; windowMs = 2_000L; configKey = "1920x1080@60"; encoderGeneration = 7L; targetFps = 60
        networkKbps = 800_000L; networkAtMs = nowMs
        audioState = AudioEncodedProgress.State.LOCAL_PROGRESS; audioAtMs = nowMs
        previewLimited = false; previewFps = 30; previewAtMs = nowMs
        groupCount = 1; destinationCount = 1; freshHealthyCount = 1; configuredPixelsPerSecond = 124_416_000L
        freshMeasuredPixelsPerSecond = 124_416_000L; multistreamHasEvidence = true; multistreamMeasuredAtMs = nowMs
        transactionInFlight = false; transactionUpdatedAtMs = nowMs
        batteryPercent = 80; batteryAtMs = nowMs; powerSaveMode = false
    }

    // ---- 1. Classic + dual heartbeat paths compose identical evidence honesty ----
    @Test fun classicAndDualHeartbeatComposeIdenticalEvidenceHonesty() {
        val svcAsi = AsiCoordinator()
        // Same honest inputs, both paths feed the SAME session-fenced bridge stack.
        val classic = svcAsi.runtimeAdaptation(now, freshInputs(now))
        val dual = svcAsi.smartAuto(now, freshInputs(now))
        assertNotNull(dual)
        assertEquals(classic.action, dual!!.action)
        assertEquals(classic.evidence.sessionId, dual.evidence.sessionId)
        assertTrue(classic.evidence.isClean)
        assertEquals(classic.action, RuntimeAdaptationCoordinator.Action.HOLD)
        // The loop caches a fresh evaluation for the same cadence bucket.
        val again = svcAsi.smartAuto(now + 1_000L, freshInputs(now + 1_000L))
        assertEquals(dual.action, again?.action)
    }

    // ---- 2. Slow group degraded; healthy sibling unaffected ----
    @Test fun degradedSiblingNeverHealthyAndSiblingUnaffected() {
        val inputs = freshInputs(now).apply {
            destinationCount = 2; freshHealthyCount = 1; degradedCount = 1; unmeasuredCount = 0
            groupCount = 2; freshMeasuredPixelsPerSecond = 124_416_000L / 2
        }
        val asi = AsiCoordinator()
        val d = asi.runtimeAdaptation(now, inputs)
        // degraded sibling forces a NON-healthy decision; never HOLD-clean
        assertTrue(!d.evidence.isClean)
        assertTrue(d.evidence.multistream.severity != RuntimePerformanceEvidence.Severity.OK)
        assertTrue(d.evidence.multistream.freshHealthyCount >= 1) // the healthy sibling is preserved
        // reserved/retirement counts must not inflate healthy siblings
        val inputs2 = freshInputs(now).apply {
            destinationCount = 2; freshHealthyCount = 2; degradedCount = 0; retirementReservedSlots = 3; reservationHeld = 2
        }
        val d2 = asi.runtimeAdaptation(now, inputs2)
        assertEquals(3, d2.evidence.multistream.retirementReservedSlots)
        assertEquals(2, d2.evidence.multistream.reservationHeld)
    }

    // ---- 3. Retirement slots never corrupt reservation identity ----
    @Test fun retirementSlotsAreHonestAndNeverInflateReservationOrHealth() {
        val inputs = freshInputs(now).apply {
            destinationCount = 1; freshHealthyCount = 1; reservationHeld = 2; retirementReservedSlots = 4
        }
        val asi = AsiCoordinator()
        val d = asi.runtimeAdaptation(now, inputs)
        assertEquals(2, d.evidence.multistream.reservationHeld)
        assertEquals(4, d.evidence.multistream.retirementReservedSlots)
        assertEquals(1, d.evidence.multistream.freshHealthyCount)
        // reservation held + healthy sibling — must not read as fully healthy
        assertNotEquals(RuntimePerformanceEvidence.Severity.OK, d.evidence.multistream.severity)
        assertTrue(d.evidence.reasons.any { it.contains("reservations held") })
    }

    // ---- 4. Sustained degradation → actuator ----
    @Test fun sustainedDegradationDrivesCandidateAndGate() {
        val inputs = freshInputs(now).apply {
            measuredFps = 30; measuredAtMs = now; windowMs = 2_500L; targetFps = 60
        }
        val asi = AsiCoordinator()
        val d = asi.runtimeAdaptation(now, inputs)
        assertEquals(RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, d.action)
        assertEquals(30, d.fpsSuggested)
        // the honest candidate derived by the classic heartbeat derivation is the one the gate would take
        val candidate = FpsStepDownCandidateDerivation.derive("1080p", 60, 0, { _, _ -> null })
        assertNotNull(candidate)
        assertEquals("1080p", candidate!!.quality)
        assertEquals(30, candidate!!.fps)
        assertEquals(FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS, candidate.source)
        // the gate accepts exactly this candidate — nothing fabricated
        val recovery = TransactionalQualityRecovery(1L)
        val gate = QualityStepGate(recovery)
        val outcome = gate.begin(d.evidence, candidate, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, now)
        assertTrue(outcome is QualityStepGate.BeginOutcome.Started)
        assertTrue(gate.isInFlight())
        // markApplied with a real id — never a fabricated/self-assigned id
        gate.markApplied(777L, now)
        gate.onTerminal(777L, "COMMITTED_DOWNSTREAM_VERIFIED", now)
        assertFalse(gate.isInFlight())
    }

    // ---- 5. Stale/unsupported evidence refused ----
    @Test fun staleOrUnsupportedCandidatesAreRefused() {
        val recovery = TransactionalQualityRecovery(1L)
        val gate = QualityStepGate(recovery)
        val staleSnapshot = snapshotFor(now, 2L) // different session — stale
        val candidate = FpsStepDownCandidateDerivation.derive("1080p", 60, 0, { _, _ -> null })
        assertTrue(candidate != null)
        val refused = gate.begin(staleSnapshot, candidate!!, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, now)
        assertTrue(refused is QualityStepGate.BeginOutcome.Refused)
        // floor + lowest resolution (720p@30) — no lower rung — honestly null
        assertNull(FpsStepDownCandidateDerivation.derive("720p", 30, 0, { _, _ -> null }))
        // unsupported rung (explicit false) → null candidate
        assertNull(FpsStepDownCandidateDerivation.derive("1080p", 60, 0, { _, _ -> false }))
        // emergency action refused even with fresh healthy evidence
        val fresh = snapshotFor(now, 1L)
        val emergency = gate.begin(fresh, candidate ?: FpsStepDownCandidate("1080p", 30, 4_000, FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS, "test"), RuntimeAdaptationCoordinator.Action.EMERGENCY, now)
        assertTrue(emergency is QualityStepGate.BeginOutcome.Refused)
    }

    private fun snapshotFor(nowMs: Long, sessionId: Long): RuntimePerformanceEvidence.Snapshot {
        val asi = AsiCoordinator() // unused; only classification of evidence is under test
        val input = RuntimePerformanceEvidence.EvidenceInput(
            sessionId = sessionId, atMs = nowMs,
            device = RuntimePerformanceEvidence.Device(thermalStatus = 0, thermalStatusAtMs = nowMs, cpuPercent = 10.0, cpuAtMs = nowMs, availMemoryBytes = 3_000_000_000L, totalMemoryBytes = 4_000_000_000L, memoryAtMs = nowMs),
            streaming = RuntimePerformanceEvidence.Streaming(targetFps = 60, measuredFps = 58, measuredAtMs = nowMs, windowMs = 2_000L, configKey = "1920x1080@60", encoderGeneration = 7L, groupId = "g"),
            network = RuntimePerformanceEvidence.Network(800_000L, nowMs, false),
            audio = RuntimePerformanceEvidence.Audio(AudioEncodedProgress.State.LOCAL_PROGRESS, nowMs),
            preview = RuntimePerformanceEvidence.Preview(false, 30, null, nowMs),
            multistream = RuntimePerformanceEvidence.Multistream(groupCount = 1, destinationCount = 1, freshHealthyCount = 1, configuredPixelsPerSecond = 124_416_000L, hasEvidence = true, measuredAtMs = nowMs),
            transaction = RuntimePerformanceEvidence.Transaction(false, null, null, nowMs)
        )
        return RuntimePerformanceEvidence(sessionId = 1L).snapshot(nowMs, input)
    }

    // ---- 6. Downstream verification required; rollback honoured ----
    @Test fun downstreamVerificationRequiredAndRollbackHonoured() {
        val tx = TransactionalQualityRecovery(1L)
        val snap = snapshotFor(now, 1L)
        assertTrue(tx.begin(TransactionalQualityRecovery.Candidate("1080p@30", TransactionalQualityRecovery.Direction.STEP_DOWN, "fps_step_down", RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap, now).ok)
        assertTrue(tx.prepare(now).ok)
        // commit before verification is refused — downstream proof required
        assertFalse(tx.commit(now).ok)
        assertTrue(tx.markApplied(now, 42L).ok)
        assertTrue(tx.markVerifying(now).ok)
        assertTrue(tx.commit(now).ok)
        assertEquals(TransactionalQualityRecovery.State.COMMITTED, tx.currentState())
        tx.reset()
        // rollback path
        assertTrue(tx.begin(TransactionalQualityRecovery.Candidate("1080p@30", TransactionalQualityRecovery.Direction.STEP_DOWN, "fps_step_down", RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN), snap, now).ok)
        assertTrue(tx.prepare(now).ok)
        assertTrue(tx.markApplied(now, 43L).ok)
        assertTrue(tx.markVerifying(now).ok)
        assertTrue(tx.rollback(now, "verify failed").ok)
        assertEquals(TransactionalQualityRecovery.State.ROLLED_BACK, tx.currentState())
        tx.reset()
        assertFalse(tx.isInFlight())
    }

    // ---- 7. ABR no second controller — honest network read only ----
    @Test fun networkReadOnlyNoSecondController() {
        val asi = AsiCoordinator()
        // No network sample yet — the honest answer is null, never a fabricated "healthy".
        assertNull(asi.currentNetworkEvidence())
        // Drive the shared ABR path with pressure and verify the read mirrors it.
        val sample = SustainableAbrPolicy.Sample(now, 1_000_000L, 2_000_000, 2_000_000, BitratePolicy.rangeFor("1080p", 60).minBps, true, true)
        val health = SharedNetworkHealth.Assessment(false, true, listOf(0), emptyList(), false, null, null, 0, null, false, setOf(0), mapOf(0 to 1L))
        val decision = asi.evaluateNetwork(sample, "1080p", 60, false, health)
        // automatic=false → no command must ever be issued; honest HOLD, no silent auto-bitrate
        assertNull(decision.plan.bitrate?.commandedBps)
        assertEquals("HOLD", decision.plan.bitrate?.result)
        val evidence = asi.currentNetworkEvidence()
        assertNotNull(evidence)
        assertTrue(evidence!!.pressure)
        assertFalse(evidence.healthy)
    }

    // ---- 8. Low battery — optional work only, never quality reduction ----
    @Test fun lowBatteryOptionalWorkOnly() {
        val inputs = freshInputs(now).apply { batteryPercent = 10; batteryAtMs = now; powerSaveMode = false }
        val d = asiShotAsBridge(inputs)
        assertEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, d.action)
        assertNull(d.fpsSuggested)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.RESOLUTION_STEP_DOWN, d.action)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, d.action)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, d.action)
    }

    // ---- 9. Critical thermal immediate — never masked by battery ----
    @Test fun criticalThermalImmediateNeverMaskedByBattery() {
        val inputs = freshInputs(now).apply { thermalStatus = 4; thermalStatusAtMs = now; batteryPercent = 10; batteryAtMs = now }
        val d = asiShotAsBridge(inputs)
        assertEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, d.action)
        assertTrue(d.optionalWorkOff)
    }

    private fun asiShotAsBridge(inputs: RuntimeAdaptationBridge.Inputs): RuntimeAdaptationCoordinator.Decision =
        AsiCoordinator().runtimeAdaptation(now, inputs)

    // ---- 10. Handover clears — nothing survives a session change ----
    @Test fun handoverClearsInFlightState() {
        val next = AsiCoordinator().nextSession()
        // A fresh session never inherits recovery eligibility, admission state or cached decisions.
        val d = next.smartAuto(0L, freshInputs(0L))
        assertNotNull(d)
        assertFalse(d!!.restoreEligible)
        // The OLD bridge/loop is retired — the retired decision must never resurfaces.
        val previous = AsiCoordinator()
        previous.smartAuto(0L, freshInputs(0L))
        previous.retire()
        assertNull(previous.smartAuto(0L, freshInputs(0L)))
    }

    // ---- 11. No stale-evidence recovery ----
    @Test fun staleEvidenceNeverDrivesRecovery() {
        val asi = AsiCoordinator()
        val stale = freshInputs(now).apply { measuredAtMs = now - 60_000L }
        val d = asi.runtimeAdaptation(now, stale)
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, d.action)
        assertFalse(d.restoreEligible)
    }

    // ---- 12. Concurrent joins respect reservations ----
    @Test fun concurrentJoinReservationsDontCountAsHealthyDestinations() {
        // 1 committed healthy destination + 2 reservation-held joins:
        // both reservations are honestly named, never counted as healthy.
        val inputs = freshInputs(now).apply {
            destinationCount = 1; freshHealthyCount = 1; reservationHeld = 2
        }
        val d = asiShotAsBridge(inputs)
        assertEquals(1, d.evidence.multistream.freshHealthyCount)
        assertEquals(2, d.evidence.multistream.reservationHeld)
        assertNotEquals(RuntimePerformanceEvidence.Severity.OK, d.evidence.multistream.severity)
    }

    // ---- 13. Audio invariants intact ----
    @Test fun audioEvidenceNeverClaimedOkWhileStalled() {
        val inputs = freshInputs(now).apply { audioState = AudioEncodedProgress.State.STALLED; audioAtMs = now }
        val d = asiShotAsBridge(inputs)
        assertNotEquals(AudioEncodedProgress.State.LOCAL_PROGRESS, d.evidence.audio.state)
        assertNotEquals(RuntimePerformanceEvidence.Severity.OK, d.evidence.audio.severity)
        assertFalse(d.evidence.isClean)
    }

    // ---- 14. FPS is never raised by a candidate; never fabricated ladder ----
    @Test fun candidateNeverRaisesFpsOrFabricatesResolution() {
        val candidate = FpsStepDownCandidateDerivation.derive("720p", 60, 0, { _, _ -> null })!!
        assertEquals("720p", candidate.quality) // same resolution on the same-resolution path
        assertEquals(30, candidate.fps)
        assertTrue(candidate.fps <= 30 /* never above current 60 */ )
        assertTrue(candidate.source == FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS)
    }

    // ---- 15. One in-flight gate; terminal-once ----
    @Test fun gateRefusesSecondInFlightAndCommitsExactlyOnce() {
        val recovery = TransactionalQualityRecovery(1L)
        val gate = QualityStepGate(recovery)
        val snap = snapshotFor(now, 1L)
        val candidate = FpsStepDownCandidate("1080p", 30, 4_000, FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS, "fps_step_down")
        assertTrue(gate.begin(snap, candidate, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, now) is QualityStepGate.BeginOutcome.Started)
        // second request refused
        assertTrue(gate.begin(snap, candidate, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, now) is QualityStepGate.BeginOutcome.Refused)
        gate.markApplied(7L, now)
        gate.onTerminal(7L, "COMMITTED_DOWNSTREAM_VERIFIED", now)
        assertFalse(gate.isInFlight())
        // duplicate onTerminal is a no-op — never a second advance
        gate.onTerminal(7L, "COMMITTED_DOWNSTREAM_VERIFIED", now)
        assertFalse(gate.isInFlight())
        // fresh step-down is allowed after reset
        assertTrue(gate.begin(snap, candidate, RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, now) is QualityStepGate.BeginOutcome.Started)
    }
}
