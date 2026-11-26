package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DirectQuotaReserveTest {

    private val now = 1_800_000_000_000L
    private val statsCap = DirectQuota.DAY_CAP - DirectQuota.LIVE_RESERVE

    @Test
    fun viewerStatsStopAtTheReserveBoundary() {
        var stored: String? = null
        repeat(statsCap) {
            val next = DirectQuota.spend(stored, now, 1, statsCap)
            assertNotNull("stats poll ${it + 1} should be allowed", next)
            stored = next!!.second
        }
        assertNull("the next stats poll must be refused", DirectQuota.spend(stored, now, 1, statsCap))
    }

    @Test
    fun fiveLiveTransitionsFitAfterStatsHaveUsedTheirShare() {
        var stored: String? = null
        repeat(statsCap) { stored = DirectQuota.spend(stored, now, 1, statsCap)!!.second }
        repeat(5) {
            val next = DirectQuota.spend(stored, now, YouTubeDirectApi.COST_TRANSITION)
            assertNotNull("transition ${it + 1} must still be allowed", next)
            stored = next!!.second
        }
        assertEquals(statsCap + 5 * YouTubeDirectApi.COST_TRANSITION, DirectQuota.spentToday(stored, now))
    }

    @Test
    fun defaultCapStillAllowsProvisioningAndTransitions() {
        var stored: String? = null
        repeat(statsCap) { stored = DirectQuota.spend(stored, now, 1, statsCap)!!.second }
        // A default-cap spend (provisioning / transitions) is still allowed here.
        assertNotNull(DirectQuota.spend(stored, now, YouTubeDirectApi.COST_INSERT))
    }
}
