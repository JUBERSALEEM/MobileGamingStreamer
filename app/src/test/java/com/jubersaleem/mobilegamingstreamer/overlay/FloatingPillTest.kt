package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the compact pill shows, and when it omits a value. */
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
    fun aStatisticIsOmittedUntilItIsReal() {
        assertNull(FloatingMetrics.pillStat("WATCHING", null))
        assertNull(FloatingMetrics.pillStat("WATCHING", -1L))
        assertEquals("WATCHING 0", FloatingMetrics.pillStat("WATCHING", 0L))
        assertEquals("WATCHING 1.2K", FloatingMetrics.pillStat("WATCHING", 1_234L))
        assertEquals("MSGS 9", FloatingMetrics.pillStat("MSGS", 9L))
    }

    @Test
    fun thePillListsExactlyTheThreeStatistics() {
        val view = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/LiveDashboardView.kt").readText()
        assertTrue(view.contains("\"MSGS\""))
        assertTrue(view.contains("\"WATCHING\""))
        assertTrue(view.contains("\"TIME "))
    }

    @Test
    fun aDurationIsOmittedBeforeTheLiveStartIsConfirmed() {
        assertNull(FloatingMetrics.pillDuration(liveStartMs = null, nowMs = 5_000L))
        assertNull(FloatingMetrics.pillDuration(liveStartMs = 0L, nowMs = 5_000L))
        assertEquals("01:05", FloatingMetrics.pillDuration(liveStartMs = 1_000L, nowMs = 66_000L))
        assertEquals("1:02:03", FloatingMetrics.pillDuration(liveStartMs = 1_000L, nowMs = 1_000L + 3_723_000L))
    }

    @Test
    fun theMeasurementSampleIsWorstCaseAndOnlyTheDebugPreviewUsesIt() {
        val now = 10_000_000L
        val sample = LiveDashboardState.measurementSample(FloatingStatus.LIVE, now)
        assertEquals("99.9K", LiveDashboardState.formatCount(sample.messages))
        assertEquals("12.3K", LiveDashboardState.formatCount(sample.watching))
        assertEquals("1:12:34", FloatingMetrics.pillDuration(sample.liveSinceMs, now))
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
    fun whenTooWideTheStatisticsAreHiddenInPriorityOrderAndTheChipIconAndExpandAreNever() {
        val view = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/LiveDashboardView.kt").readText()
        // MSGS goes first, then WATCHING, then TIME. These are the only ones hidden.
        assertTrue(view.contains("listOf(messagesView, watchingView, timeView)"))
        val hideLoop = view.substringAfter("fun pillWidthPx(").substringBefore("private fun measureRow(")
        assertFalse("the chip is never hidden", hideLoop.contains("chipView"))
        assertFalse("the icon is never hidden", hideLoop.contains("iconView"))
        assertFalse("the expand control is never hidden", hideLoop.contains("expandView"))
    }

    @Test
    fun theGapsAreStartMarginsSoAHiddenStatisticLeavesNoGap() {
        val view = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/LiveDashboardView.kt").readText()
        assertTrue(view.contains("marginStart = metrics.gapTightPx"))
        assertFalse("no spacer views that would stay when a statistic is hidden", view.contains("space("))
    }

    @Test
    fun thePillIsAlwaysTheCompactMetricSet() {
        val service = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/FloatingControlService.kt").readText()
        assertTrue(service.contains("LiveDashboardMetrics.forDensity(density, expanded = false, colors = colors)"))
    }

    @Test
    fun thePillNeverShowsAStopButton() {
        // The compact pill's only controls are the icon and the expand target.
        // Stop is in the card, behind confirmation. This reads the view source.
        val view = java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/overlay/LiveDashboardView.kt").readText()
        assertFalse(view.contains("\"STOP"))
        assertTrue(view.contains("Expand floating controls"))
    }
}
