package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Stats poll pace (quota-optimization task). The cadence lives in
 * [YouTubeSessionTelemetry]: the user's mode — 5 min NORMAL (default),
 * 10 min battery saver, MANUAL (no automatic polls); ordinary failures
 * keep the mode pace until [YouTubeSessionTelemetry.MAX_SOFT_FAILS]
 * consecutive soft failures back off 10 min; a 403 quotaExceeded latches
 * to a bounded 5-minute retry. The first poll of a session lands after
 * [YouTubeSessionTelemetry.FIRST_POLL_DELAY_MS].
 */
class DirectStatsBackoffTest {

    @Test
    fun theFirstPollHasNoArtificialStartupDelay() {
        assertEquals(0L, YouTubeSessionTelemetry.FIRST_POLL_DELAY_MS)
    }

    @Test
    fun normalPaceIsFiveMinutesAndSaverIsTen() {
        assertEquals(
            300_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.NORMAL, 0, false
            )
        )
        assertEquals(
            600_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.BATTERY_SAVER, 0, false
            )
        )
    }

    @Test
    fun aFewSoftFailuresKeepTheModePace() {
        assertEquals(
            300_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.NORMAL,
                YouTubeSessionTelemetry.MAX_SOFT_FAILS - 1, false
            )
        )
    }

    @Test
    fun sustainedSoftFailuresBackOffToTenMinutes() {
        assertEquals(600_000L, YouTubeSessionTelemetry.FAILURE_BACKOFF_MS)
        assertEquals(
            600_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.NORMAL,
                YouTubeSessionTelemetry.MAX_SOFT_FAILS, false
            )
        )
        // The failure backoff applies in battery-saver mode too: a
        // failing pipe is checked at 10 min regardless of the cadence
        // (the policy's failure branch precedes the mode branch).
        assertEquals(
            600_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.BATTERY_SAVER,
                YouTubeSessionTelemetry.MAX_SOFT_FAILS, false
            )
        )
    }

    @Test
    fun quotaExhaustionLatchesToAFiveMinuteRetry() {
        assertEquals(300_000L, YouTubeSessionTelemetry.QUOTA_EXHAUSTED_RETRY_MS)
        assertEquals(
            300_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.NORMAL, 0, true
            )
        )
        // Even battery saver uses the quota retry (it is shorter).
        assertEquals(
            300_000L,
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.BATTERY_SAVER, 0, true
            )
        )
    }

    @Test
    fun manualModeNeverSchedulesAutomaticPolls() {
        assertNull(
            YouTubeSessionTelemetry.statsIntervalMs(
                YouTubeSessionTelemetry.StatsMode.MANUAL, 0, false
            )
        )
    }
}
