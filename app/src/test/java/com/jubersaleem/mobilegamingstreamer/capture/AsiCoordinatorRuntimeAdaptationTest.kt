package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * AsiCoordinator-level integration of the unified runtime adaptation surface:
 * the bridge is session-scoped, advisory-only and carries the exact evidence.
 */
class AsiCoordinatorRuntimeAdaptationTest {

    private fun inputs(nowMs: Long, thermalStatus: Int? = 0) = RuntimeAdaptationBridge.Inputs().apply {
        this.thermalStatus = thermalStatus
        this.thermalStatusAtMs = nowMs
        this.memoryLow = false
        this.memoryAtMs = nowMs
        this.availMemoryBytes = 2_000_000_000L
        this.totalMemoryBytes = 4_000_000_000L
        this.measuredFps = 60
        this.measuredAtMs = nowMs
        this.windowMs = 2_000L
        this.targetFps = 60
        this.networkKbps = 800_000L
        this.networkAtMs = nowMs
        this.cpuPercent = 10.0
        this.cpuAtMs = nowMs
        this.audioState = AudioEncodedProgress.State.LOCAL_PROGRESS
        this.audioAtMs = nowMs
        this.previewLimited = false
        this.previewFps = 60
        this.previewAtMs = nowMs
        this.multistreamHasEvidence = true
        this.multistreamMeasuredAtMs = nowMs
        this.groupCount = 1
        this.destinationCount = 1
        this.freshHealthyCount = 1
        this.configuredPixelsPerSecond = 124_416_000L
        this.batteryPercent = 80
        this.batteryTempDeciC = 27
        this.batteryAtMs = nowMs
        this.powerSaveMode = false
    }

    @Test fun healthyCoordinatorComposesHoldDecisionWithEvidence() {
        val asi = AsiCoordinator()
        val decision = asi.runtimeAdaptation(100_000L, inputs(100_000L))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, decision.action)
        assertTrue(decision.evidence.isClean)
        assertEquals(asi.sessionId, decision.evidence.sessionId)
    }

    @Test fun criticalThermalOnCoordinatorStillEmergenciesWithoutMutatingActuation() {
        val asi = AsiCoordinator()
        asi.runtimeAdaptation(0L, inputs(0L, thermalStatus = 4))
        val decision = asi.runtimeAdaptation(35_000L, inputs(35_000L, thermalStatus = 4))
        assertEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, decision.action)
        assertTrue(decision.optionalWorkOff)
        // The plan state is NOT pushed through this path
        assertEquals(AsiCoordinator.State.INITIALIZING, asi.snapshot().state)
    }

    @Test fun sessionFenceNeverClaimsRecoveryEvenWhenHealthy() {
        val asi = AsiCoordinator()
        // Fresh instance (a different session); the old bridge is gone, not shared
        val next = asi.nextSession()
        assertNotEquals(asi.sessionId, next.sessionId)
        val decision = next.runtimeAdaptation(0L, inputs(0L))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, decision.action)
        assertFalse(decision.restoreEligible)
    }

    @Test fun staleEvidenceInsideCoordinatorBridgeHolds() {
        val asi = AsiCoordinator()
        val stale = inputs(100_000L).apply { this.thermalStatusAtMs = 100_000L - 60_000L }
        val decision = asi.runtimeAdaptation(100_000L, stale)
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, decision.action)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.RECOVER, decision.action)
    }
}
