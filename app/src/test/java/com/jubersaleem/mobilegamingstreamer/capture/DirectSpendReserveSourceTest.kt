package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source pin (same style as PhaseNStructureTest), scoped to function bodies:
 *  - the background lifecycle poll spends under the LIVE reserve (directStatsSpend),
 *    never from the full cap, so it cannot take the units a LIVE transition needs;
 *  - every successful Direct spend is counted for the per-session report.
 */
class DirectSpendReserveSourceTest {

    private fun service(): String {
        val path = "capture/RtmpBroadcastService.kt"
        val file = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        ).first { it.exists() }
        return file.readText()
    }

    /** Text from a member's declaration up to the next member declaration. */
    private fun body(src: String, signature: String): String {
        val after = src.substringAfter(signature)
        return after.substringBefore("\n    private fun ").substringBefore("\n    /**")
    }

    @Test
    fun lifecycleCheckSpendsUnderTheLiveReserve() {
        val lifecycle = body(service(), "private fun pollDirectLifecycleOnce(")
        assertTrue(lifecycle.contains("directStatsSpend(YouTubeDirectApi.COST_BROADCAST_GET)"))
        assertFalse(lifecycle.contains("directSpend("))
    }

    @Test
    fun everySuccessfulDirectSpendIsCounted() {
        val spend = body(service(), "private fun directSpendCapped(")
        assertTrue(spend.contains("directSessionUnits.addAndGet(cost)"))
    }
}
