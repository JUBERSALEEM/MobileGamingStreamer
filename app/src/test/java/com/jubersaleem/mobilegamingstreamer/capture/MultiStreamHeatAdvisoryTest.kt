package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Sustained aggregate multi-stream heat advisory. It is driven by fresh device
 * heat proxies plus sustained multi-stream pixel demand — never by a Celsius
 * claim, never by a receiver/encoder measurement, and never by stale evidence.
 */
class MultiStreamHeatAdvisoryTest {
    private fun evidence(
        nowMs: Long,
        sustainedHeatPressure: Boolean,
        thermalStatus: Int? = 0,
        statusAtMs: Long? = nowMs
    ) = RuntimePerformanceEvidence.EvidenceInput(
        sessionId = 7L,
        atMs = nowMs,
        device = RuntimePerformanceEvidence.Device(
            thermalStatus = thermalStatus,
            thermalStatusAtMs = statusAtMs,
            sustainedHeatPressure = sustainedHeatPressure
        )
    )

    @Test fun freshSustainedHeatBoundsOptionalWorkAfterSustainedWindowWithoutLoweringHealthyEncodedFps() {
        val evidence = RuntimePerformanceEvidence(7L)
        val bridge = RuntimeAdaptationBridge(7L)
        val snapshot = evidence.snapshot(10_000L, evidence(10_000L, sustainedHeatPressure = true))
        assertEquals(RuntimePerformanceEvidence.Severity.WARNING, snapshot.device.thermalSeverity)
        assertTrue(snapshot.reasons.any { it.contains("sustained aggregate multi-stream heat") })

        val decision = bridge.evaluate(10_000L, RuntimeAdaptationBridge.Inputs().apply {
            thermalStatus = 0
            thermalStatusAtMs = 10_000L
            sustainedHeatPressure = true
        })
        // First 10 s sample arms sustained pressure; optional work is trimmed,
        // encoded FPS stays at the user's 60 FPS target while proven healthy.
        assertEquals(ThermalAdaptivePolicy.Level.WARNING, decision.thermalLevel)
        assertNull(decision.encodedCapFps)

        val coordinator = RuntimeAdaptationCoordinator()
        val sustainedDecision = coordinator.evaluate(25_000L, snapshot)
        assertEquals(ThermalAdaptivePolicy.Level.WARNING, sustainedDecision.thermalLevel)
        assertNull(sustainedDecision.encodedCapFps)
        assertEquals(30, sustainedDecision.previewCapFps)
        assertTrue(sustainedDecision.optionalWorkOff)
    }

    @Test fun staleOrMissingDeviceEvidenceNeverActivatesSustainedHeatAdvisory() {
        val evidence = RuntimePerformanceEvidence(7L)
        val stale = evidence.snapshot(30_000L, evidence(30_000L, sustainedHeatPressure = true,
            thermalStatus = 0, statusAtMs = 1_000L))
        assertFalse(stale.device.sustainedHeatPressure)
        assertEquals(RuntimePerformanceEvidence.Severity.UNKNOWN, stale.device.thermalSeverity)

        val noDeviceEvidence = evidence.snapshot(30_000L, evidence(30_000L, sustainedHeatPressure = true,
            thermalStatus = null, statusAtMs = null))
        assertFalse(noDeviceEvidence.device.sustainedHeatPressure)

        val coordinator = RuntimeAdaptationCoordinator()
        assertEquals(ThermalAdaptivePolicy.Level.NORMAL,
            coordinator.evaluate(30_000L, noDeviceEvidence).thermalLevel)
    }
}
