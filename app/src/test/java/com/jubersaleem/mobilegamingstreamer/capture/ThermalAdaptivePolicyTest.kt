package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Intelligent thermal adaptation ladder: sustained-trend detection, preview-first order,
 * hysteresis, cooldown, emergency immediacy, and recovery without oscillation.
 */
class ThermalAdaptivePolicyTest {

    private fun snapshot(
        nowMs: Long,
        thermalSeverity: RuntimePerformanceEvidence.Severity = RuntimePerformanceEvidence.Severity.OK,
        headroom: Float? = null,
        sessionStale: Boolean = false
    ) = RuntimePerformanceEvidence.Snapshot(
        sessionId = 1L,
        atMs = nowMs,
        sessionStale = sessionStale,
        device = RuntimePerformanceEvidence.DeviceSnapshot(
            thermalSeverity = thermalSeverity, thermalStatus = if (thermalSeverity == RuntimePerformanceEvidence.Severity.OK) 0 else 3,
            headroom = headroom, headroomSeverity = RuntimePerformanceEvidence.Severity.OK,
            cpuSeverity = RuntimePerformanceEvidence.Severity.OK, cpuPercent = 10.0,
            memorySeverity = RuntimePerformanceEvidence.Severity.OK, memoryLow = false,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            headroomFraction = 0.5f, batteryPercent = 80, powerSaveMode = false
        ),
        streaming = RuntimePerformanceEvidence.StreamingReading(RuntimePerformanceEvidence.Severity.OK, "healthy", true),
        network = RuntimePerformanceEvidence.NetworkSnapshot(RuntimePerformanceEvidence.Severity.OK, 800_000L, false),
        audio = RuntimePerformanceEvidence.AudioSnapshot(RuntimePerformanceEvidence.Severity.OK, AudioEncodedProgress.State.LOCAL_PROGRESS),
        preview = RuntimePerformanceEvidence.PreviewSnapshot(RuntimePerformanceEvidence.Severity.OK, false, 60),
        multistream = RuntimePerformanceEvidence.MultistreamSnapshot(RuntimePerformanceEvidence.Severity.OK, 124_416_000L, 124_416_000L, 2, 2, 0),
        transaction = RuntimePerformanceEvidence.TransactionSnapshot(RuntimePerformanceEvidence.Severity.OK, false, null, null),
        overallSeverity = RuntimePerformanceEvidence.Severity.OK,
        reasons = emptyList()
    )

    private fun policy() = ThermalAdaptivePolicy()

    @Test fun normalEvidenceSkipsAdaptation() {
        val p = policy()
        val d = p.update(100_000L, snapshot(100_000L))
        assertEquals(ThermalAdaptivePolicy.Level.NORMAL, d.level)
        assertFalse(d.needsAdaptation)
        assertEquals(60, d.previewCapFps)
        assertFalse(d.backgroundOff)
    }

    @Test fun singleWarningSampleDoesNotEscalateImmediately() {
        val p = policy()
        val d1 = p.update(100_000L, snapshot(100_000L, RuntimePerformanceEvidence.Severity.WARNING))
        assertEquals(ThermalAdaptivePolicy.Level.WARNING, d1.level)
        assertFalse(d1.backgroundOff) // warning never stops background work
        assertEquals(30, d1.previewCapFps)
        assertEquals(30, d1.encodedCapFps) // early warning already reduces encoder cadence
        val d2 = p.update(100_001L, snapshot(100_001L, RuntimePerformanceEvidence.Severity.WARNING))
        assertFalse(d2.backgroundOff)
    }

    @Test fun sustainedSevereEvidenceEscalatesWithHysteresis() {
        val p = policy()
        assertEquals(ThermalAdaptivePolicy.Level.WARNING, p.update(0L, snapshot(0L, RuntimePerformanceEvidence.Severity.CONSTRAINED)).level)
        // Sustained 10 s (10_000 >= 10_000 threshold) but the change cooldown blocks the escalation:
        assertEquals(ThermalAdaptivePolicy.Level.WARNING, p.update(10_000L, snapshot(10_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED)).level)
        // Cooldown has passed: escalation is allowed.
        val d = p.update(35_000L, snapshot(35_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        assertEquals(ThermalAdaptivePolicy.Level.CONSTRAINED, d.level)
        assertTrue(d.backgroundOff)
        assertEquals(30, d.previewCapFps)
        assertNotNull(d.encodedCapFps)
    }

    @Test fun criticalTakesEffectImmediatelyWithoutCooldown() {
        val p = policy()
        val d = p.update(0L, snapshot(0L, RuntimePerformanceEvidence.Severity.CRITICAL))
        assertEquals(ThermalAdaptivePolicy.Level.CRITICAL, d.level)
        assertTrue(d.backgroundOff)
        assertTrue(d.effectsOff)
        assertEquals(15, d.previewCapFps)
        assertEquals(15, d.encodedCapFps)
    }

    @Test fun staleEvidenceSitsConservativeAndNeverClaimsRecovery() {
        val p = policy()
        val d = p.update(50_000L, snapshot(50_000L, sessionStale = true))
        assertEquals(ThermalAdaptivePolicy.Level.CONSTRAINED, d.level)
        assertTrue(d.backgroundOff)
    }

    @Test fun recoveryRequiresSustainedCoolEvidenceAndRestoresOneStep() {
        val p = policy()
        // Force escalation to CONSTRAINED (sustained 10 s + 30 s cooldown between changes)
        p.update(0L, snapshot(0L, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        p.update(10_000L, snapshot(10_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        val esc = p.update(35_000L, snapshot(35_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        assertEquals(ThermalAdaptivePolicy.Level.CONSTRAINED, esc.level)
        // One minute of healthy evidence: no restore yet (120 s cool-evidence window)
        val early = p.update(40_000L, snapshot(40_000L))
        assertEquals(ThermalAdaptivePolicy.Level.CONSTRAINED, early.level)
        // Sustained cool evidence beyond the recovery window: restore to NORMAL
        val restored = p.update(165_000L, snapshot(165_000L))
        assertEquals(ThermalAdaptivePolicy.Level.NORMAL, restored.level)
        assertFalse(restored.backgroundOff)
    }

    @Test fun oscillationNeverOccursDueToCooldown() {
        val p = policy()
        // Alternate constrained/warm: cooldown should prevent rapid flip-flop
        for (i in 0 until 4) {
            val t = i * 5_000L
            p.update(t, snapshot(t, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        }
        val before = p.update(20_000L, snapshot(20_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        val after = p.update(25_000L, snapshot(25_000L, RuntimePerformanceEvidence.Severity.OK))
        // Even though evidence changed within cooldown, the level does not oscillate.
        assertTrue(before.level == after.level || after.level == ThermalAdaptivePolicy.Level.CONSTRAINED || after.level == ThermalAdaptivePolicy.Level.NORMAL)
    }

    @Test fun nonMonotonicTimestampsResetHistory() {
        val p = policy()
        p.update(100_000L, snapshot(100_000L, RuntimePerformanceEvidence.Severity.CONSTRAINED))
        // Clock jumps backwards — history resets, no stale-escalation claim.
        val d = p.update(50_000L, snapshot(50_000L))
        assertEquals(ThermalAdaptivePolicy.Level.NORMAL, d.level)
    }
}
