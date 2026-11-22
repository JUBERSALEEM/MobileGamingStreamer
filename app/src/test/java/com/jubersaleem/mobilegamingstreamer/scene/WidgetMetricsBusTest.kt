package com.jubersaleem.mobilegamingstreamer.scene

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * K9 metrics bus: field-owned writes never clobber each other, and the
 * persisted form round-trips the provider half while NEVER restoring
 * the live bit (connection truth comes only from the running service).
 */
class WidgetMetricsBusTest {

    @Test
    fun writersOwnTheirFieldsOnly() {
        WidgetMetricsBus.update(SceneLiveWidgets.WidgetMetrics.EMPTY)
        WidgetMetricsBus.markViewerCount(42L)
        WidgetMetricsBus.markLive(true)
        val current = WidgetMetricsBus.current
        assertEquals(42L, current.viewerCount)
        assertEquals(true, current.live)
        // A later provider write keeps connection truth intact.
        WidgetMetricsBus.markViewerState(SceneLiveWidgets.ViewerState.DISCONNECTED)
        val after = WidgetMetricsBus.current
        assertEquals(true, after.live)
        assertEquals(42L, after.viewerCount)
        assertEquals(
            SceneLiveWidgets.ViewerState.DISCONNECTED,
            after.viewerState
        )
        WidgetMetricsBus.update(SceneLiveWidgets.WidgetMetrics.EMPTY)
    }

    @Test
    fun negativeCountClampsOnWrite() {
        WidgetMetricsBus.update(SceneLiveWidgets.WidgetMetrics.EMPTY)
        WidgetMetricsBus.markViewerCount(-5L)
        assertEquals(0L, WidgetMetricsBus.current.viewerCount)
        WidgetMetricsBus.update(SceneLiveWidgets.WidgetMetrics.EMPTY)
    }

    @Test
    fun snapshotRoundTripsWithoutLive() {
        val snapshot = SceneLiveWidgets.WidgetMetrics(
            viewerCount = 1234L,
            viewerState = SceneLiveWidgets.ViewerState.LOADING,
            live = true
        )
        val decoded = WidgetMetricsBus.decodeSnapshot(WidgetMetricsBus.encodeSnapshot(snapshot))
        assertEquals(1234L, decoded.viewerCount)
        assertEquals(SceneLiveWidgets.ViewerState.LOADING, decoded.viewerState)
        assertFalse("live must never restore from disk", decoded.live)
    }

    @Test
    fun nullCountRoundTrips() {
        val decoded = WidgetMetricsBus.decodeSnapshot(
            WidgetMetricsBus.encodeSnapshot(SceneLiveWidgets.WidgetMetrics.EMPTY)
        )
        assertNull(decoded.viewerCount)
        assertEquals(SceneLiveWidgets.ViewerState.UNAVAILABLE, decoded.viewerState)
    }

    @Test
    fun corruptSnapshotSelfHealsToEmpty() {
        for (raw in listOf(null, "", "  ", "no-pipe", "1|2|3", "abc|LOADING", "-1|LOADING", "42|NOPE", "4.2|LOADING")) {
            val decoded = WidgetMetricsBus.decodeSnapshot(raw)
            assertEquals("input $raw", SceneLiveWidgets.WidgetMetrics.EMPTY, decoded)
        }
    }
}
