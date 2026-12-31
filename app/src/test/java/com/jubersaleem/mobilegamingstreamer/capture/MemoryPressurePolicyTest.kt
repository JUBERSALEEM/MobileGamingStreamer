package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Intelligent memory-pressure management: optional-work-first, sustained-pressure
 * detection, low-memory callback handling, recovery and UNKNOWN honesty.
 */
class MemoryPressurePolicyTest {

    private fun snap(
        nowMs: Long,
        memorySeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        memoryLow: Boolean? = false,
        headroomFraction: Float? = 0.5f,
        sessionStale: Boolean = false
    ) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L, atMs = nowMs, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = RuntimePerformanceEvidence.Severity.OK, thermalStatus = 0,
            headroom = null, headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = memorySeverity, memoryLow = memoryLow,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = headroomFraction, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(RuntimePerformanceEvidence.Severity.OK, "ok", true),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 100L, null, 1, 1, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = RuntimePerformanceEvidence.Severity.OK,
        reasons = emptyList()
    )

    private fun policy() = MemoryPressurePolicy()

    @Test fun healthyMemoryAllowsOptionalWork() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L))
        assertEquals(MemoryPressurePolicy.Level.OK, d.level)
        assertFalse(d.active)
        assertFalse(d.previewLimited)
    }

    @Test fun lowMemoryFlagComposesConstrained() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED, memoryLow = true, headroomFraction = 0.25f))
        assertTrue(d.previewLimited || d.effectsLimited)
        assertTrue(d.active)
    }

    @Test fun criticalHeadroomIsEmergencyNotOptionalWork() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.CRITICAL, headroomFraction = 0.06f))
        assertTrue(d.memoryEmergency)
        assertTrue(d.previewLimited)
        assertTrue(d.overlayLimited)
    }

    @Test fun unknownMemoryEvidenceIsNeverHealthy() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.UNKNOWN, memoryLow = null, headroomFraction = null))
        assertTrue(d.previewLimited)
        assertEquals(MemoryPressurePolicy.Level.WARNING, d.level)
    }

    @Test fun sessionFencedSnapshotNeverReleasesOptionalWork() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, sessionStale = true))
        assertTrue(d.previewLimited)
        assertTrue(d.message.contains("stale"))
    }

    @Test fun sustainedHealthyMemoryRestoresOptionalWork() {
        val p = policy()
        // Sustained pressure: constrained from the start
        val d1 = p.update(0L, snap(0L, RuntimePerformanceEvidence.Severity.CONSTRAINED, headroomFraction = 0.1f))
        assertTrue(d1.active)
        // Healthy evidence, gradually accumulating
        p.update(10_000L, snap(10_000L))
        // Recovery after 120 s of sustained healthy evidence
        val restored = p.update(130_000L, snap(130_000L))
        assertEquals(MemoryPressurePolicy.Level.OK, restored.level)
        assertFalse(restored.active)
    }

    @Test fun nonMonotonicTimestampsResetHistory() {
        val p = policy()
        p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED, headroomFraction = 0.1f))
        val reset = p.update(50_000L, snap(50_000L))
        assertEquals(MemoryPressurePolicy.Level.OK, reset.level)
    }
}
