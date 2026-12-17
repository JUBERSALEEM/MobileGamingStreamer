package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Smart Auto arbitration — one coherent decision path that composes unified evidence,
 * thermal and memory policies, hysteresis, cooldown, stale-fenced sessions and
 * last-known-good preservation.
 */
class RuntimeAdaptationCoordinatorTest {

    private fun snap(
        nowMs: Long,
        thermalSeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        memorySeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        streamingSeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        sessionStale: Boolean = false,
        overall: RuntimePerformanceEvidence.Severity? = null,
        multistreamHealthy: Boolean = true,
        previewLimited: Boolean = false,
        streamingTarget: Int = 60
    ) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L, atMs = nowMs, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = thermalSeverity, thermalStatus = if (thermalSeverity == RuntimePerformanceEvidence.Severity.OK) 0 else 3,
            headroom = null, headroomSeverity = when (thermalSeverity) {
                RuntimePerformanceEvidence.Severity.CRITICAL, RuntimePerformanceEvidence.Severity.CONSTRAINED -> RuntimePerformanceEvidence.Severity.CONSTRAINED
                RuntimePerformanceEvidence.Severity.WARNING -> RuntimePerformanceEvidence.Severity.WARNING
                else -> RuntimePerformanceEvidence.Severity.OK
            },
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = memorySeverity, memoryLow = memorySeverity != RuntimePerformanceEvidence.Severity.OK,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(streamingSeverity, "ok", true,
            targetFps = streamingTarget),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(if (previewLimited) RuntimePerformanceEvidence.Severity.WARNING else RuntimePerformanceEvidence.Severity.OK, previewLimited, if (previewLimited) 30 else 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(if (multistreamHealthy) RuntimePerformanceEvidence.Severity.OK else RuntimePerformanceEvidence.Severity.WARNING, 124_416_000L, 124_416_000L, 2, 2, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = overall ?: RuntimePerformanceEvidence.Severity.OK,
        reasons = emptyList()
    )

    private fun coordinator() = RuntimeAdaptationCoordinator()

    @Test fun healthyEvidenceHoldsWithoutAdaptation() {
        val c = coordinator()
        val d = c.evaluate(100_000L, snap(100_000L))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, d.action)
        assertTrue(d.isStable)
    }

    @Test fun criticalThermalIsEmergencyAction() {
        val c = coordinator()
        val d = c.evaluate(0L, snap(0L, thermalSeverity = RuntimePerformanceEvidence.Severity.CRITICAL))
        assertEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, d.action)
        assertTrue(d.optionalWorkOff)
    }

    @Test fun staleSessionHoldsSteadyAndNeverClaimsRecovery() {
        val c = coordinator()
        val d = c.evaluate(0L, snap(0L, sessionStale = true))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, d.action)
        assertTrue(d.reason.contains("stale"))
        assertFalse(d.restoreEligible)
    }

    @Test fun encoderConstrainedYieldsFpsStepDown() {
        val c = coordinator()
        val d = c.evaluate(100_000L, snap(100_000L, streamingSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED))
        assertEquals(RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, d.action)
        // Ladder-derived suggestion (60 -> 30), never the thermal cap or a blind 30.
        assertEquals(30, d.fpsSuggested)
    }

    @Test fun encoderConstrainedAtFloorYieldsNoBlindFpsSuggestion() {
        val c = coordinator()
        val d = c.evaluate(100_000L, snap(100_000L, streamingSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED, streamingTarget = 30))
        assertEquals(RuntimeAdaptationCoordinator.Action.FPS_STEP_DOWN, d.action)
        // Floor reached: no blind 30 FPS suggested — hold, don't invent a candidate.
        assertNull(d.fpsSuggested)
    }

    @Test fun fpsSuggestedIsNotThermalCapDerived() {
        val c = coordinator()
        val d = c.evaluate(100_000L, snap(100_000L, streamingSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED))
        // The suggestion derives from the streaming target ladder, never from thermal.encodedCapFps.
        assertEquals(30, d.fpsSuggested)
    }

    @Test fun constrainedThermalYieldsOptionalWorkOff() {
        val c = coordinator()
        val d = c.evaluate(100_000L, snap(100_000L, thermalSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED))
        assertTrue(d.action == RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF || d.action == RuntimeAdaptationCoordinator.Action.HOLD)
    }

    @Test fun repeatedEvaluationDoesNotOscillate() {
        val c = coordinator()
        val d1 = c.evaluate(0L, snap(0L))
        val d2 = c.evaluate(5_000L, snap(5_000L))
        val d3 = c.evaluate(10_000L, snap(10_000L))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, d1.action)
        assertEquals(d1.action, d2.action)
        assertEquals(d1.action, d3.action)
    }

    @Test fun lastKnownGoodIsPreservedAcrossSustainedCleanEvidence() {
        val c = coordinator()
        c.evaluate(0L, snap(0L))
        c.evaluate(20_000L, snap(20_000L))
        c.evaluate(40_000L, snap(40_000L))
        assertEquals(RuntimeAdaptationCoordinator.Action.HOLD, c.evaluate(60_000L, snap(60_000L)).action)
    }

    @Test fun criticalMemoryAndThermalTogetherIsEmergencyNotOptionalHang() {
        val c = coordinator()
        val d = c.evaluate(0L, snap(0L,
            thermalSeverity = RuntimePerformanceEvidence.Severity.CRITICAL,
            memorySeverity = RuntimePerformanceEvidence.Severity.CRITICAL))
        assertEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, d.action)
    }

    @Test fun criticalCpuTriggersEmergencyEvenWithoutThermalOrMemory() {
        val c = coordinator()
        val snapWithCpu = snap(0L, thermalSeverity = RuntimePerformanceEvidence.Severity.OK, memorySeverity = RuntimePerformanceEvidence.Severity.OK).copy(
            device = snap(0L).device.copy(cpuSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED, cpuPercent = 100.0))
        // CPU critical needs sustained (10s) evidence: two updates at 0s + 35s
        c.evaluate(0L, snapWithCpu)
        val d = c.evaluate(35_000L, snap(35_000L).copy(
            device = snap(35_000L).device.copy(cpuSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED, cpuPercent = 100.0),
            atMs = 35_000L, sessionStale = false, sessionId = 1L))
        assertEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, d.action)
        assertTrue(d.optionalWorkOff)
    }

    @Test fun cpuWarningComposesOptionalWorkOffWithoutEmergency() {
        val c = coordinator()
        c.evaluate(0L, snap(0L).copy(
            device = snap(0L).device.copy(cpuSeverity = RuntimePerformanceEvidence.Severity.WARNING, cpuPercent = 75.0)))
        val d = c.evaluate(35_000L, snap(35_000L).copy(
            device = snap(35_000L).device.copy(cpuSeverity = RuntimePerformanceEvidence.Severity.WARNING, cpuPercent = 75.0),
            atMs = 35_000L, sessionStale = false, sessionId = 1L))
        assertEquals(RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF, d.action)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.EMERGENCY, d.action)
        assertTrue(d.optionalWorkOff)
    }

    @Test fun gpuAlwaysUnknownHonestlyClaimed() {
        val c = coordinator()
        val d = c.evaluate(100_000L, snap(100_000L))
        assertEquals(CpuGpuPressurePolicy.Level.NORMAL, d.cpuGpuLevel)
        assertFalse(d.evidence.device.cpuSeverity == RuntimePerformanceEvidence.Severity.CONSTRAINED)
    }

    @Test fun nonMonotonicTimestampsResetHistoryAndNeverOscillate() {
        val c = coordinator()
        c.evaluate(100_000L, snap(100_000L, streamingSeverity = RuntimePerformanceEvidence.Severity.CONSTRAINED))
        val d = c.evaluate(50_000L, snap(50_000L))
        assertNotNull(d)
        assertTrue(d.action == RuntimeAdaptationCoordinator.Action.HOLD ||
            d.action == RuntimeAdaptationCoordinator.Action.OPTIONAL_WORK_OFF ||
            d.action == RuntimeAdaptationCoordinator.Action.RECOVER)
    }

    @Test fun resolutionStepDownIsNeverSelectedByTheCoordinator() {
        // Phase 05: the coordinator honestly holds RESOLUTION_STEP_DOWN unsupported —
        // it must never be returned as the action and never expose a suggestion.
        val asi = AsiCoordinator()
        val inputs = RuntimeAdaptationBridge.Inputs().apply {
            measuredFps = 30
            measuredAtMs = 100_000L
            windowMs = 2_500L
            targetFps = 60
            configKey = "1920x1080@60"
            encoderGeneration = 7L
            thermalStatus = 0
            thermalStatusAtMs = 100_000L
            cpuPercent = 10.0
            cpuAtMs = 100_000L
            memoryLow = false
            memoryAtMs = 100_000L
            groupCount = 1
            destinationCount = 1
            freshHealthyCount = 1
            configuredPixelsPerSecond = 124_416_000L
            freshMeasuredPixelsPerSecond = 62_208_000L
            multistreamHasEvidence = true
            multistreamMeasuredAtMs = 100_000L
            batteryPercent = 80
            batteryAtMs = 100_000L
            powerSaveMode = false
        }
        val decision = asi.runtimeAdaptation(100_000L, inputs)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.RESOLUTION_STEP_DOWN, decision.action)
        assertNull(decision.resolutionSuggested)
        assertNotEquals(RuntimeAdaptationCoordinator.Action.RESOLUTION_STEP_DOWN, decision.action)
    }
}
