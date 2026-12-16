package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.*
import org.junit.Test

class WorkloadSummaryBuilderTest {

    private fun profile(quality: String = "1080p", fps: Int = 60) =
        DestinationProfile(quality = quality, fps = fps)

    @Test fun unmeasuredPipelineIsUnknownNeverFabricated() {
        val entry = WorkloadSummaryBuilder.entries(listOf(
            WorkloadSummaryBuilder.Input("a", profile(), running = true, active = true,
                terminal = false, transportUp = true, measuredFps = 0, encoderGeneration = 0L, lastMeasuredAtMs = -1L)
        )).single()
        assertEquals(ActiveWorkloadSummary.State.UNKNOWN, entry.state)
        assertNull(entry.measuredFps)
        assertEquals(0L, entry.encoderGeneration)
        assertEquals("", entry.configKey)
        assertFalse(entry.hasFreshEvidence(NOW, 30_000L))
    }

    @Test fun transportUpWithFreshFpsIsLocalProgressAndUsable() {
        val p = profile()
        val entry = WorkloadSummaryBuilder.entries(listOf(
            WorkloadSummaryBuilder.Input("a", p, running = true, active = true,
                terminal = false, transportUp = true, measuredFps = 60, encoderGeneration = 7L,
                lastMeasuredAtMs = NOW, windowMs = 500L)
        )).single()
        assertEquals(ActiveWorkloadSummary.State.LOCAL_PROGRESS, entry.state)
        assertTrue(entry.hasFreshEvidence(NOW, 30_000L, 7L))
        // The exact config key must match the CURRENT profile, not a retired one.
        assertEquals(ActiveWorkloadSummary.Entry.configKeyOf(p), entry.configKey)
    }

    @Test fun transportDownDoesNotClaimHealthyWorkload() {
        val entry = WorkloadSummaryBuilder.entries(listOf(
            WorkloadSummaryBuilder.Input("a", profile(), running = true, active = true,
                terminal = false, transportUp = false, measuredFps = 60, encoderGeneration = 1L,
                lastMeasuredAtMs = NOW, windowMs = 500L)
        )).single()
        assertEquals(ActiveWorkloadSummary.State.OBSERVING, entry.state)
        // OBSERVING is not healthy evidence even though FPS is live.
        assertFalse(entry.isHealthy)
    }

    @Test fun terminalPipelineIsFailedNotHealthy() {
        val entry = WorkloadSummaryBuilder.entries(listOf(
            WorkloadSummaryBuilder.Input("a", profile(), running = false, active = true,
                terminal = true, transportUp = false, measuredFps = 0, encoderGeneration = 0L,
                lastMeasuredAtMs = -1L, failure = "encoder failed")
        )).single()
        assertEquals(ActiveWorkloadSummary.State.FAILED, entry.state)
        assertEquals("encoder failed", entry.failure)
        assertFalse(entry.hasFreshEvidence(NOW, 30_000L))
    }

    @Test fun summaryFreshnessRejectsRetiredOrMismatchedGeneration() {
        val fresh = WorkloadSummaryBuilder.entries(listOf(
            WorkloadSummaryBuilder.Input("a", profile(), running = true, active = true,
                terminal = false, transportUp = true, measuredFps = 60, encoderGeneration = 1L,
                lastMeasuredAtMs = NOW, windowMs = 500L)
        ))
        // Current generation moved on: the old window must not validate.
        val stale = ActiveWorkloadSummary.summarize(fresh, NOW, currentGenerations = mapOf("a" to 2L))
        assertEquals(0, stale.measuredCount)
        assertNull(stale.freshMeasuredEncodedPixelsPerSecond)

        // Matching generation: the entry validates as measured.
        val ok = ActiveWorkloadSummary.summarize(fresh, NOW, currentGenerations = mapOf("a" to 1L))
        assertEquals(1, ok.measuredCount)
    }

    private companion object { const val NOW = 10_000L }
}
