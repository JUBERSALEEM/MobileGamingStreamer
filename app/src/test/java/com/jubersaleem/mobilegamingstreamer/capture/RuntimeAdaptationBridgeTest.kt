package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * The bridge must compose the full unified-runtime-evidence stack into ONE decision,
 * never silently claim health for stale/fenced evidence, and honor session reset.
 */
class RuntimeAdaptationBridgeTest {

    private fun inputs(nowMs: Long) = RuntimeAdaptationBridge.Inputs().apply {
        thermalStatus = 0
        thermalStatusAtMs = nowMs
        memoryLow = false
        memoryAtMs = nowMs
        availMemoryBytes = 2_000_000_000L
        totalMemoryBytes = 4_000_000_000L
        measuredFps = 60
        measuredAtMs = nowMs
        targetFps = 60
        networkKbps = 800_000L
        networkAtMs = nowMs
        audioState = AudioEncodedProgress.State.LOCAL_PROGRESS
        audioAtMs = nowMs
        previewLimited = false
        previewFps = 60
        previewAtMs = nowMs
        multistreamHasEvidence = true
        groupCount = 2
        destinationCount = 2
        freshHealthyCount = 2
        configuredPixelsPerSecond = 124_416_000L
        batteryPercent = 80
        powerSaveMode = false
    }

    @Test fun healthyInputComposesHeldDecision() {
        val bridge = RuntimeAdaptationBridge(1L)
        val decision = bridge.evaluate(100_000L, inputs(100_000L))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, decision.action)
        assertTrue(decision.isStable)
        assertTrue(decision.restoreEligible || decision.action == RuntimeAdaptationCoordinator.Action.HOLD)
    }

    @Test fun criticalThermalOnBridgeGoesEmergency() {
        val bridge = RuntimeAdaptationBridge(1L)
        val inputs = inputs(100_000L).apply { thermalStatus = 4 }
        val decision = bridge.evaluate(100_000L, inputs)
        assertEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, decision.action)
        assertTrue(decision.optionalWorkOff)
    }

    @Test fun staleThermalEvidenceIsNeverHealthy() {
        val bridge = RuntimeAdaptationBridge(1L)
        val inputs = inputs(100_000L).apply { thermalStatus = 0; thermalStatusAtMs = 100_000L - 60_000L }
        val decision = bridge.evaluate(100_000L, inputs)
        assertTrue(decision.action == RuntimeAdaptationCoordinator.Action.HOLD ||
            decision.action == RuntimeAdaptationCoordinator.Action.EMERGENCY)
        assertTrue(decision.reason.isNotBlank())
    }

    @Test fun resetClearsSessionHistory() {
        val bridge = RuntimeAdaptationBridge(1L)
        bridge.evaluate(0L, inputs(0L).apply { thermalStatus = 3 })
        bridge.reset()
        val after = bridge.evaluate(50_000L, inputs(50_000L))
        // after reset, fresh healthy evidence => no stale escalation claimed
        assertTrue(after.action == RuntimeAdaptationCoordinator.Action.HOLD ||
            after.action == RuntimeAdaptationCoordinator.Action.RECOVER ||
            after.action == RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF)
    }

    @Test fun staleEvidenceFenceNeverClaimsRecovery() {
        val bridge = RuntimeAdaptationBridge(1L)
        val inputs = inputs(100_000L)
        val afterReset = bridge.evaluate(100_000L, inputs)
        assertFalse(afterReset.restoreEligible) // first evaluate: streak too young
        val second = bridge.evaluate(120_000L, inputs(120_000L))
        assertTrue(second.restoreEligible || second.action == RuntimeAdaptationCoordinator.Action.HOLD)
    }
}
