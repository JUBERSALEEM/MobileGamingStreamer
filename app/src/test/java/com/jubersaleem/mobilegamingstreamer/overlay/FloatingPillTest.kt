package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The status chip words, the debug measurement sample, and the pill's controls. */
class FloatingPillTest {

    @Test
    fun theChipWordFollowsTheSixStates() {
        assertEquals("IDLE", LiveDashboardState(floatingStatus = FloatingStatus.IDLE).chipWord())
        assertEquals("STARTING", LiveDashboardState(floatingStatus = FloatingStatus.STARTING).chipWord())
        assertEquals("RECONNECTING", LiveDashboardState(floatingStatus = FloatingStatus.RECONNECTING).chipWord())
        assertEquals("LIVE", LiveDashboardState(live = true, streaming = true, floatingStatus = FloatingStatus.LIVE).chipWord())
        assertEquals("STOPPING", LiveDashboardState(live = true, streaming = true, floatingStatus = FloatingStatus.STOPPING).chipWord())
        assertEquals("ERROR", LiveDashboardState(floatingStatus = FloatingStatus.ERROR).chipWord())
    }

    @Test
    fun withoutAStatusTheFlagsDecideAndLiveNeedsTheLiveFlag() {
        assertEquals("IDLE", LiveDashboardState().chipWord())
        assertEquals("STARTING", LiveDashboardState(streaming = true).chipWord())
        assertEquals("LIVE", LiveDashboardState(streaming = true, live = true).chipWord())
    }

    @Test
    fun theMeasurementSampleIsWorstCaseAndOnlyTheDebugPreviewUsesIt() {
        val now = 10_000_000L
        val sample = LiveDashboardState.measurementSample(FloatingStatus.LIVE, now)
        assertEquals("99.9K", LiveDashboardState.formatCount(sample.messages))
        assertEquals("12.3K", LiveDashboardState.formatCount(sample.watching))
        assertEquals("1:12:34", FloatingMetrics.duration(sample.liveSinceMs, now))
        assertEquals("LIVE", sample.chipWord())
        assertEquals(null, LiveDashboardState.measurementSample(FloatingStatus.IDLE, now).messages)

        val service = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt").readText()
        val sampleAt = service.indexOf("LiveDashboardState.measurementSample(")
        val realAt = service.indexOf("view.render(\n            LiveDashboardState(")
        assertTrue("the sample is used", sampleAt > 0)
        assertTrue("the real bar is rendered from live data, not the sample", realAt > sampleAt)
        assertTrue("the sample is only reached from the debug preview", service.substring(0, sampleAt).contains("if (layoutPreview) {"))
    }

    @Test
    fun thePillNeverShowsAStopButton() {
        // The compact pill's only controls are the icon and the expand target.
        // Stop is in the card, behind confirmation. This reads the view source.
        val view = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/LiveDashboardView.kt").readText()
        assertFalse(view.contains("\"STOP"))
        assertTrue(view.contains("Expand floating controls"))
    }

    @Test
    fun theGapsAreStartMarginsSoTheRowHasNoSpacerViews() {
        val view = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/LiveDashboardView.kt").readText()
        assertTrue(view.contains("marginStart = metrics.gapTightPx"))
        assertFalse("no spacer views in the row", view.contains("space("))
    }

    @Test
    fun thePillIsAlwaysTheCompactMetricSet() {
        val service = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt").readText()
        assertTrue(service.contains("LiveDashboardMetrics.forDensity(density, expanded = false, colors = colors)"))
    }
}
