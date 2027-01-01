package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/** Pure display-refresh ceiling tests. Local monitor only; no encoded-profile assertions here. */
class RefreshRatePolicyTest {
    @Test fun normalizeHzRejectsUnusableAndBoundsSaneRefreshRates() {
        assertNull(RefreshRatePolicy.normalizeHz(null))
        assertNull(RefreshRatePolicy.normalizeHz(Float.NaN))
        assertNull(RefreshRatePolicy.normalizeHz(0f))
        assertNull(RefreshRatePolicy.normalizeHz(-60f))
        assertEquals(60, RefreshRatePolicy.normalizeHz(59.94f))
        assertEquals(90, RefreshRatePolicy.normalizeHz(90.0f))
        assertEquals(120, RefreshRatePolicy.normalizeHz(120.0f))
        assertEquals(144, RefreshRatePolicy.normalizeHz(144.0f))
        assertEquals(30, RefreshRatePolicy.normalizeHz(20f))
        assertEquals(144, RefreshRatePolicy.normalizeHz(240f))
    }

    @Test fun displayMaxFpsPrefersSupportedModesThenActiveThenDefault() {
        assertEquals(120, RefreshRatePolicy.displayMaxFps(60f, listOf(60f, 90f, 120f)))
        assertEquals(144, RefreshRatePolicy.displayMaxFps(60f, listOf(59.94f, 144f)))
        assertEquals(90, RefreshRatePolicy.displayMaxFps(90f, emptyList()))
        assertEquals(90, RefreshRatePolicy.displayMaxFps(90f, listOf(Float.NaN)))
        assertEquals(RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS, RefreshRatePolicy.displayMaxFps(null, emptyList()))
    }

    @Test fun effectiveCapNeverExceedsDisplayOrSafetyCeiling() {
        assertEquals(120, RefreshRatePolicy.effectivePreviewCap(120, 120))
        assertEquals(60, RefreshRatePolicy.effectivePreviewCap(120, 60))
        assertEquals(60, RefreshRatePolicy.effectivePreviewCap(60, 120))
        assertEquals(90, RefreshRatePolicy.effectivePreviewCap(90, 144))
        assertEquals(30, RefreshRatePolicy.effectivePreviewCap(120, 30))
        assertEquals(15, RefreshRatePolicy.effectivePreviewCap(144, 15))
        assertEquals(1, RefreshRatePolicy.effectivePreviewCap(0, 0))
        assertEquals(144, RefreshRatePolicy.effectivePreviewCap(999, 999))
    }

    @Test fun thermalPolicyRecoversToDisplayRefreshCeilingNotHardcodedSixty() {
        val p = ThermalWorkloadPolicy(120)
        assertEquals(120, p.update(0, 0, 0.2f).previewFps)
        // A single warning sample only starts the pressure clock; 30 FPS needs
        // sustained warning pressure (10 s). Critical evidence applies at once.
        assertEquals(120, p.update(10_000, 3, null).previewFps)
        assertEquals(30, p.update(20_000, 3, null).previewFps)
        assertEquals(15, p.update(22_000, 4, null).previewFps)
        // Cool evidence starts a 120 s recovery window before restoring.
        assertEquals(15, p.update(142_000, 0, 0.2f).previewFps)
        assertEquals(120, p.update(262_000, 0, 0.2f).previewFps)
    }

    @Test fun previewClockAdmitsFullDisplayRefreshRateWhenCapAllows() {
        for (hz in listOf(90, 120, 144)) {
            val c = PreviewFrameClock()
            val admitted = (0 until hz * 10).count { c.take(it * 1_000_000_000L / hz, hz) }
            assertTrue("$hz Hz display admitted $admitted frames", admitted in (hz * 10 - 2)..(hz * 10 + 2))
        }
    }
}
