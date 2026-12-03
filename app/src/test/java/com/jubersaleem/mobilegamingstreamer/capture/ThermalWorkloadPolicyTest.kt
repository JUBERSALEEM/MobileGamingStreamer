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
}
