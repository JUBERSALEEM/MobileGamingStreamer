package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewCpuPressureTest {
    @Test fun sustainedHighAppCpuLimitsOnlyOptionalPreviewAndRequiresSustainedRecovery() {
        val policy = PreviewCpuPressure()
        for (t in 0L..20_000L step 10_000L) policy.observe(t, 320f, 4)
        assertEquals(30, policy.previewCap())
        for (t in 30_000L..80_000L step 10_000L) policy.observe(t, 100f, 4)
        assertEquals(30, policy.previewCap())
        policy.observe(90_000L, 100f, 4)
        // Recovery restores the display-refresh-aware optional preview ceiling,
        // not a hardcoded 60 FPS cap.
        assertEquals(RefreshRatePolicy.MAX_DISPLAY_FPS, policy.previewCap())
    }

    @Test fun staleMissingAndConflictingSamplesCannotInventRecovery() {
        val policy = PreviewCpuPressure()
        for (t in 0L..20_000L step 10_000L) policy.observe(t, 400f, 4)
        for (t in 30_000L..80_000L step 10_000L) policy.observe(t, 0f, 4)
        policy.observe(80_000L, null, null)
        policy.observe(100_000L, 0f, 4) // the gap breaks continuity
        assertEquals(30, policy.previewCap())
        policy.observe(110_000L, null, 4)
        assertEquals(30, policy.copyHistory().previewCap())
    }

    @Test fun isolatedHighOrUnknownCpuDoesNotDegradePreview() {
        val policy = PreviewCpuPressure()
        policy.observe(0, 400f, 4); policy.observe(10_000, null, 4)
        policy.observe(20_000, 400f, 4); policy.observe(30_000, 300f, null)
        assertEquals(RefreshRatePolicy.MAX_DISPLAY_FPS, policy.previewCap())
    }
    @Test fun coordinatorAppliesCpuPressureToPreviewAndPreservesItAcrossSessions() {
        val asi = AsiCoordinator()
        for (t in 0L..20_000L step 10_000L) {
            asi.observeMemory(t, false)
            asi.observeVitals(t, processCpuPercent = 400f, availableCpuCount = 4)
            asi.evaluateThermal(t, 0, t, null, null)
        }
        assertEquals(30, asi.snapshot().previewFps)
        val next = asi.nextSession()
        next.observeVitals(30_000, processCpuPercent = null, availableCpuCount = 4)
        next.evaluateThermal(30_000, 0, 30_000, null, null)
        assertEquals(30, next.snapshot().previewFps)
    }
}
