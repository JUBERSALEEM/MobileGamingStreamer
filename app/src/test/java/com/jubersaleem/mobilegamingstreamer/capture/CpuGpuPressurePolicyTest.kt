package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Intelligent CPU/GPU pressure policy — sustained-detection, honest GPU (never claimed
 * healthy), hysteresis + cooldown, no recovery from fenced sessions.
 */
class CpuGpuPressurePolicyTest {

    private fun snap(
        nowMs: Long,
        cpuSeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        cpuPercent: Double? = 10.0,
        sessionStale: Boolean = false
    ) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L, atMs = nowMs, sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = RuntimePerformanceEvidence.Severity.OK, thermalStatus = 0,
            headroom = null, headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = cpuSeverity, cpuPercent = cpuPercent,
            memorySeverity = RuntimePerformanceEvidence.Severity.OK, memoryLow = false,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(RuntimePerformanceEvidence.Severity.OK, "ok", true),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 0L, null, 1, 1, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = RuntimePerformanceEvidence.Severity.OK,
        reasons = emptyList()
    )

    private fun policy() = CpuGpuPressurePolicy()

    @Test fun healthyCpuSkipsAdaptation() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L))
        assertEquals(CpuGpuPressurePolicy.Level.NORMAL, d.level)
        assertFalse(d.backgroundOff)
    }

    @Test fun singleWarningSampleDoesNotEscalate() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.WARNING, 75.0))
        // warning severity is accepted, but sustained threshold 10s means no CONSTRAINED yet
        assertEquals(CpuGpuPressurePolicy.Level.WARNING, d.level)
        assertTrue(d.effectsOff)
        assertFalse(d.backgroundOff)
    }

    @Test fun sustainedWarningEscalatesConstrained() {
        val p = policy()
        p.update(0L, snap(0L, RuntimePerformanceEvidence.Severity.WARNING, 75.0))
        val d = p.update(35_000L, snap(35_000L, RuntimePerformanceEvidence.Severity.WARNING, 75.0))
        assertEquals(CpuGpuPressurePolicy.Level.CONSTRAINED, d.level)
        assertTrue(d.backgroundOff)
        assertTrue(d.effectsOff)
    }

    @Test fun sustainedConstrainedEscalatesCriticalAndImmediatelyStopsOptionalWork() {
        val p = policy()
        p.update(0L, snap(0L, RuntimePerformanceEvidence.Severity.CONSTRAINED, 105.0))
        val d = p.update(35_000L, snap(35_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED, 105.0))
        assertEquals(CpuGpuPressurePolicy.Level.CRITICAL, d.level)
        assertTrue(d.backgroundOff)
    }

    @Test fun unknownCpuNeverReadsAsHealthy() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.UNKNOWN, null))
        assertEquals(CpuGpuPressurePolicy.Level.NORMAL, d.level) // not claimed healthy-hostile
        assertTrue(d.gpuAvailable == false)
    }

    @Test fun gpuIsAlwaysUnknownHonest() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.OK, 10.0))
        assertFalse(d.gpuAvailable)
    }

    @Test fun sessionFencedSnapshotNeverClaimsRecovery() {
        val p = policy()
        val d = p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.OK, 10.0, sessionStale = true))
        assertEquals(CpuGpuPressurePolicy.Level.CONSTRAINED, d.level)
        assertTrue(d.backgroundOff)
    }

    @Test fun recoveryRequiresSustainedHealthyEvidence() {
        val p = policy()
        p.update(0L, snap(0L, RuntimePerformanceEvidence.Severity.CONSTRAINED, 105.0))
        p.update(35_000L, snap(35_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED, 105.0))
        val before = p.update(40_000L, snap(40_000L, RuntimePerformanceEvidence.Severity.OK, 10.0))
        assertEquals(CpuGpuPressurePolicy.Level.CRITICAL, before.level)
        val after = p.update(165_000L, snap(165_000L, RuntimePerformanceEvidence.Severity.OK, 10.0))
        assertEquals(CpuGpuPressurePolicy.Level.NORMAL, after.level)
    }

    @Test fun nonMonotonicTimestampsResetHistory() {
        val p = policy()
        p.update(100_000L, snap(100_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED, 105.0))
        val d = p.update(50_000L, snap(50_000L, RuntimePerformanceEvidence.Severity.OK, 10.0))
        assertEquals(CpuGpuPressurePolicy.Level.NORMAL, d.level)
    }

    @Test fun oscillationIsBlockedByCooldown() {
        val p = policy()
        p.update(0L, snap(0L, RuntimePerformanceEvidence.Severity.WARNING, 75.0))
        val d = p.update(5_000L, snap(5_000L, RuntimePerformanceEvidence.Severity.OK, 10.0))
        // Cooldown: no switch back to NORMAL even though evidence is healthy now
        assertNotEquals(CpuGpuPressurePolicy.Level.NORMAL, d.level)
    }
}
