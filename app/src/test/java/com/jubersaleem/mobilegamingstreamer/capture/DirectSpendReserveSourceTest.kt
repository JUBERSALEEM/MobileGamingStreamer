package com.jubersaleem.mobilegamingstreamer.capture

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source pin (same style as PhaseNStructureTest), scoped to function bodies:
 *  - the stats poll spends from the STATS partition (directStatsSpend),
 *    never from the control-plane ledger, so polling cannot take the
 *    units a LIVE transition needs;
 *  - external-end detection rides the combined videos.list response
 *    (actualEndTime) — the dedicated per-cycle lifecycle poll is
 *    retired;
 *  - every accepted Direct reservation is counted for the local per-session estimate.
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
    fun statsPollSpendsFromTheStatsPartition() {
        val source = service()
        val poll = body(source, "private fun pollDirectStatsOnce(broadcastId: String, workerToken: Long): Boolean {")
        assertTrue(poll.contains("if (!directStatsGate.accepts(workerToken)) return false"))
        assertTrue(poll.contains("spend = { cost ->"))
        assertTrue(poll.contains("reserved = directStatsSpend(cost, sessionUnits, workerToken)"))
        assertFalse("no control-ledger spend in the stats poll", poll.contains("::directSpend\n"))
        val statsSpend = body(source, "private fun directStatsSpend(")
        assertTrue(statsSpend.contains("DirectQuota.STATS_CAP, DirectQuota.KEY_STATS_LEDGER"))
        assertTrue(statsSpend.contains("sessionUnits"))
        assertTrue(statsSpend.contains("directStatsGate.accepts(workerToken)"))
    }

    @Test
    fun thePerCycleLifecyclePollIsRetired() {
        val service = service()
        assertFalse(
            "external-end detection must ride the stats poll, not a per-cycle getBroadcast",
            service.contains("fun pollDirectLifecycleOnce(")
        )
        assertTrue(service.contains("outcome.stats.actualEndMs != null"))
    }

    @Test
    fun everySuccessfulDirectSpendIsCounted() {
        val spend = body(service(), "private fun directSpendCapped(")
        assertTrue(spend.contains("if (accepted) (sessionUnits ?: directSessionUnits).addAndGet(cost)"))
    }
}
