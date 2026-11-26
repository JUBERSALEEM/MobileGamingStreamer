package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The WATCHING/VIEWS poll cadence (device-reported: the 60 s crawl read as broken). */
class DirectStatsPaceTest {

    @Test
    fun theFirstMinutesPollFast() {
        assertEquals(15_000L, DirectStatsPace.intervalMs(0L, 0))
        assertEquals(15_000L, DirectStatsPace.intervalMs(60_000L, 0))
        assertEquals(15_000L, DirectStatsPace.intervalMs(DirectStatsPace.FAST_WINDOW_MS - 1, 0))
    }

    @Test
    fun steadyStatePollsTwiceAsOftenAsTheOldCrawl() {
        assertEquals(30_000L, DirectStatsPace.intervalMs(DirectStatsPace.FAST_WINDOW_MS, 0))
        assertEquals(30_000L, DirectStatsPace.intervalMs(3_600_000L, 0))
        assertTrue(DirectStatsPace.STEADY_MS < 60_000L)
    }

    @Test
    fun aFailingPathBacksOffUntilItRecovers() {
        assertEquals(15_000L, DirectStatsPace.intervalMs(0L, DirectStatsPace.MAX_SOFT_FAILS - 1))
        assertEquals(90_000L, DirectStatsPace.intervalMs(0L, DirectStatsPace.MAX_SOFT_FAILS))
        assertEquals(90_000L, DirectStatsPace.intervalMs(3_600_000L, 10))
    }

    @Test
    fun theQuotaBudgetStaysTrivialNextToChat() {
        // 4 polls/min at fast pace × 1 unit vs chat's 5 units per poll —
        // the stats pace must stay far below the chat's share of the
        // 10k daily budget even for a 3-hour session.
        val worstCasePerHour = (3_600_000L / DirectStatsPace.FAST_MS) * DirectStats.COST
        assertTrue("fast pace must stay cheap", worstCasePerHour <= 240L)
    }
}
