package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coordinated daily partitions (device estimates): Direct control
 * plane [DirectQuota.CONTROL_CAP], viewer stats [DirectQuota.STATS_CAP],
 * chat ledger [YouTubeChatApi.DEFAULT_DAY_CAP] — one shared Google
 * pool of 10,000 units/day reset midnight Pacific, with headroom left
 * over. Refusals here happen BEFORE the network call; a real
 * `quotaExceeded` from the API stays authoritative regardless.
 */
class DirectQuotaReserveTest {

    private val now = 1_800_000_000_000L

    @Test
    fun viewerStatsStopAtTheirPartitionCap() {
        var stored: String? = null
        repeat(DirectQuota.STATS_CAP) {
            val next = DirectQuota.spend(stored, now, 1, DirectQuota.STATS_CAP)
            assertNotNull("stats poll ${it + 1} should be allowed", next)
            stored = next!!.second
        }
        assertNull(
            "the next stats poll must be refused",
            DirectQuota.spend(stored, now, 1, DirectQuota.STATS_CAP)
        )
    }

    @Test
    fun controlPlaneKeepsItsOwnBudgetEvenAfterStatsExhaustTheirs() {
        var stats: String? = null
        repeat(DirectQuota.STATS_CAP) {
            stats = DirectQuota.spend(stats, now, 1, DirectQuota.STATS_CAP)!!.second
        }
        // A separate ledger slot: the exhausted stats partition cannot
        // starve the transitions that attach YouTube chat.
        var control: String? = null
        repeat(3) {
            val next = DirectQuota.spend(
                control, now, YouTubeDirectApi.COST_TRANSITION, DirectQuota.CONTROL_CAP
            )
            assertNotNull("transition ${it + 1} must still be allowed", next)
            control = next!!.second
        }
        assertEquals(3 * YouTubeDirectApi.COST_TRANSITION, DirectQuota.spentToday(control, now))
        assertEquals(DirectQuota.STATS_CAP, DirectQuota.spentToday(stats, now))
    }

    @Test
    fun theControlPlaneRefusesWhenItsOwnPartitionIsSpent() {
        var control: String? = null
        repeat(DirectQuota.CONTROL_CAP) {
            control = DirectQuota.spend(control, now, 1, DirectQuota.CONTROL_CAP)!!.second
        }
        assertNull(
            DirectQuota.spend(control, now, YouTubeDirectApi.COST_TRANSITION, DirectQuota.CONTROL_CAP)
        )
    }

    @Test
    fun thePartitionsSumInsideTheSharedGooglePool() {
        val total = DirectQuota.CONTROL_CAP + DirectQuota.STATS_CAP + YouTubeChatApi.DEFAULT_DAY_CAP
        assertEquals(9_400, total)
        assertTrue(
            "collective ceiling must stay under Google's 10,000/day",
            total < 10_000
        )
    }
}
