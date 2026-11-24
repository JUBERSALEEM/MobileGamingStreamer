package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part D/F: the dashboard's honesty rules are pure functions, so they
 * are tested here rather than trusted to a Compose expression.
 */
class LiveDashboardModelTest {

    // ---- no fabricated numbers ----------------------------------------

    @Test
    fun anUnavailableNumberIsNeverRenderedAsZero() {
        assertEquals("—", LiveDashboardState.formatCount(null))
        // Zero is only shown when it is genuinely known to be zero.
        assertEquals("0", LiveDashboardState.formatCount(0L))
    }

    @Test
    fun countsUseCompactButHonestFormatting() {
        assertEquals("7", LiveDashboardState.formatCount(7L))
        assertEquals("999", LiveDashboardState.formatCount(999L))
        assertEquals("1K", LiveDashboardState.formatCount(1_000L))
        assertEquals("1.2K", LiveDashboardState.formatCount(1_234L))
        assertEquals("12.3K", LiveDashboardState.formatCount(12_345L))
        assertEquals("1M", LiveDashboardState.formatCount(1_000_000L))
        assertEquals("2.5M", LiveDashboardState.formatCount(2_500_000L))
    }

    // ---- duration only from confirmed live ----------------------------

    @Test
    fun durationDoesNotTickBeforeLiveIsConfirmed() {
        // The encoder may already be running while YouTube is still
        // `ready`. Showing 00:42 of "live" time then would be a lie.
        val state = LiveDashboardState(streaming = true, live = false, liveSinceMs = null)
        assertEquals(LiveDashboardState.NOT_LIVE, state.durationText(nowMs = 1_000_000L))
    }

    @Test
    fun durationMeasuresFromTheConfirmedStart() {
        val state = LiveDashboardState(
            streaming = true,
            live = true,
            liveSinceMs = 1_000_000L
        )
        assertEquals("00:00", state.durationText(nowMs = 1_000_000L))
        assertEquals("00:42", state.durationText(nowMs = 1_042_000L))
        assertEquals("12:34", state.durationText(nowMs = 1_754_000L))
    }

    @Test
    fun durationRollsIntoHours() {
        assertEquals("1:00:00", LiveDashboardState.formatDuration(3_600_000L))
        assertEquals("2:05:09", LiveDashboardState.formatDuration(
            2L * 3_600_000L + 5L * 60_000L + 9_000L
        ))
    }

    @Test
    fun aClockSkewNeverShowsNegativeTime() {
        // If the device clock steps backwards the duration clamps at 0
        // rather than rendering "-00:05".
        assertEquals("00:00", LiveDashboardState.formatDuration(-5_000L))
    }

    // ---- LIVE claim ---------------------------------------------------

    @Test
    fun liveIsNotClaimedMerelyBecauseStreamingStarted() {
        val connecting = LiveDashboardState(streaming = true, live = false)
        assertEquals("CONNECTING", connecting.statusLine())
        val live = LiveDashboardState(streaming = true, live = true)
        assertEquals("LIVE", live.statusLine())
        val stopped = LiveDashboardState(streaming = false, live = false)
        assertEquals("Stopped", stopped.statusLine())
    }

    @Test
    fun theStatusLineNamesTheDestinations() {
        assertEquals(
            "LIVE · YouTube · 1440p60",
            LiveDashboardState(
                streaming = true,
                live = true,
                destinations = "YouTube · 1440p60"
            ).statusLine()
        )
        assertEquals(
            "CONNECTING · Custom RTMP · 1080p60",
            LiveDashboardState(
                streaming = true,
                live = false,
                destinations = "Custom RTMP · 1080p60"
            ).statusLine()
        )
    }

    // ---- controls -----------------------------------------------------

    @Test
    fun stopIsOnlyOfferedWhileStreaming() {
        assertTrue(
            LiveDashboardControls.of(LiveDashboardState(streaming = true)).canStop
        )
        assertFalse(
            LiveDashboardControls.of(LiveDashboardState(streaming = false)).canStop
        )
    }

    @Test
    fun pauseIsNeverOfferedBecauseTheEngineCannotPause() {
        // A control that silently does nothing is worse than no control.
        assertFalse(
            LiveDashboardControls.of(LiveDashboardState(streaming = true, live = true)).canPause
        )
    }

    @Test
    fun chatIsOnlyOfferedWhileStreaming() {
        assertTrue(
            LiveDashboardControls.of(LiveDashboardState(streaming = true)).canOpenChat
        )
        assertFalse(
            LiveDashboardControls.of(LiveDashboardState(streaming = false)).canOpenChat
        )
    }

    @Test
    fun destinationStatesAreSplitForPerOutputDisplay() {
        val controls = LiveDashboardControls.of(
            LiveDashboardState(
                streaming = true,
                destinations = "YouTube · 1440p60 + Custom RTMP · 1080p60"
            )
        )
        assertEquals(2, controls.destinationStates.size)
        assertEquals("YouTube · 1440p60", controls.destinationStates[0])
        assertEquals("Custom RTMP · 1080p60", controls.destinationStates[1])
    }

    // ---- start clock ---------------------------------------------------

    @Test
    fun theStartedLineIsUnavailableWithoutATimestamp() {
        assertEquals("—", LiveDashboardState.formatClock(null))
        assertEquals("—", LiveDashboardState.formatClock(0L))
    }
}
