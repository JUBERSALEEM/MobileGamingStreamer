package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class ThermalWorkloadPolicyTest {
    @Test fun shortPressureDoesNotOscillateAndPersistentPressureBudgetsOnlyMonitor() {
        val p = ThermalWorkloadPolicy()
        assertEquals(60, p.update(0, 3, null).previewFps)
        assertEquals(60, p.update(9_999, 3, null).previewFps)
        assertEquals(30, p.update(10_000, 3, null).previewFps)
        assertTrue(p.update(10_001, 2, null).constrained)
    }
    @Test fun criticalIsImmediateButRecoveryNeedsTwoMinutesOfCoolEvidence() {
        val p = ThermalWorkloadPolicy()
        assertEquals(15, p.update(0, 4, null).previewFps)
        assertEquals(15, p.update(1_000, 1, 0.5f).previewFps)
        assertEquals(15, p.update(120_999, 1, 0.5f).previewFps)
        assertEquals(60, p.update(121_000, 1, 0.5f).previewFps)
    }
    @Test fun unknownAndNanAreNotCoolProofAndPressureInterruptsRecovery() {
        val p = ThermalWorkloadPolicy()
        p.update(0, 4, null)
        p.update(1_000, 0, 0.5f)
        assertEquals(15, p.update(500_000, null, Float.NaN).previewFps)
        p.update(500_001, 0, null)
        p.update(600_000, 2, null)
        assertEquals(15, p.update(650_000, 0, null).previewFps)
        assertEquals(60, p.update(770_000, 0, null).previewFps)
    }
    @Test fun headroomPressureAndRollbackHaveBoundedHonestBehavior() {
        val p = ThermalWorkloadPolicy()
        p.update(50_000, 0, 0.95f)
        assertEquals(30, p.update(60_000, 0, 0.95f).previewFps)
        assertEquals(30, p.update(10, 0, 0.2f).previewFps)
        assertEquals(60, p.update(120_010, 0, 0.2f).previewFps)
        assertNull(ThermalWorkloadPolicy.startRefusal(null))
        assertNull(ThermalWorkloadPolicy.startRefusal(3))
        assertNotNull(ThermalWorkloadPolicy.startRefusal(4))
        assertNull(ThermalWorkloadPolicy.startRefusal(99))
    }
    @Test fun previewDoesNotReplayBacklogAndOutputsHaveNoQualityMutationApi() {
        val c = PreviewFrameClock()
        assertTrue(c.take(1_000_000_000, 30))
        assertFalse(c.take(1_010_000_000, 30))
        assertTrue(c.take(1_034_000_000, 30))
        assertTrue(c.take(5_000_000_000, 15))
        assertFalse(c.take(5_000_000_001, 15))
        c.reset()
        assertTrue(c.take(5_000_000_002, 15))
    }
    @Test fun previewSixtyKeepsTargetPhaseAcrossHighRefreshSources() {
        for (hz in listOf(60, 90, 120, 144)) {
            val c = PreviewFrameClock()
            val accepted = (0 until hz * 10).count { c.take(it * 1_000_000_000L / hz, 60) }
            assertTrue("$hz Hz source admitted $accepted preview frames instead of600", accepted in 599..601)
        }
    }
    @Test fun previewThermalCapsAndRecoveryNeverReplayMissedWork() {
        for (cap in listOf(15, 30)) {
            val c = PreviewFrameClock()
            val accepted = (0 until 1440).count { c.take(it * 1_000_000_000L / 144, cap) }
            assertTrue(accepted in (cap * 10 - 1)..(cap * 10 + 1))
        }
        val c = PreviewFrameClock()
        assertTrue(c.take(1_000_000_000, 60))
        assertFalse(c.take(1_001_000_000, 15))
        assertTrue(c.take(1_067_000_000, 15))
        assertFalse(c.take(1_068_000_000, 60))
        assertTrue(c.take(1_084_000_000, 60))
        assertTrue(c.take(100_000_000_000, 60))
        assertFalse(c.take(100_000_000_001, 60))
        assertTrue(c.take(1, 60))
    }
    @Test fun retainedCriticalCapDoesNotMisreportStreamFpsOrCurrentCriticalPressure() {
        val p = ThermalWorkloadPolicy()
        p.update(0, 4, null)
        val recoveredStatus = p.update(10_000, 2, 0.5f)
        assertEquals(15, recoveredStatus.previewFps)
        assertTrue(recoveredStatus.message.contains("not stream FPS"))
        assertTrue(recoveredStatus.message.contains("cool recovery not yet confirmed"))
        assertFalse(recoveredStatus.message.contains("Thermal pressure observed"))
        assertEquals(15, p.update(20_000, null, Float.NaN).previewFps)
    }

}
