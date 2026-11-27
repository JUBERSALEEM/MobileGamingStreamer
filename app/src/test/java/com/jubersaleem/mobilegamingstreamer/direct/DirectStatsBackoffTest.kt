package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Stats poll pace. Normal polls every 20 s; a quota error (from YouTube or the
 * local guardrail) waits 60 s; other errors keep the normal pace.
 */
class DirectStatsBackoffTest {

    private val ok = DirectStats.Outcome.Ok(
        DirectStats.Stats(concurrentViewers = 3L, totalViews = 10L, polledAtMs = 0L)
    )

    @Test
    fun normalPollPaceIsTwentySeconds() {
        assertEquals(20_000L, DirectStats.POLL_INTERVAL_MS)
    }

    @Test
    fun aSuccessfulPollKeepsTheNormalPace() {
        assertEquals(DirectStats.POLL_INTERVAL_MS, DirectStats.nextPollDelayMs(ok))
    }

    @Test
    fun aQuotaErrorBacksOffToSixtySeconds() {
        val outcome = DirectStats.Outcome.Unavailable(DirectErrors.quotaGuardrail())
        assertEquals(60_000L, DirectStats.QUOTA_BACKOFF_MS)
        assertEquals(DirectStats.QUOTA_BACKOFF_MS, DirectStats.nextPollDelayMs(outcome))
    }

    @Test
    fun aTransportErrorKeepsTheNormalPace() {
        val outcome = DirectStats.Outcome.Unavailable(DirectErrors.transport())
        assertEquals(DirectStats.POLL_INTERVAL_MS, DirectStats.nextPollDelayMs(outcome))
    }
}
