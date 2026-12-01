package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P4 quota-accounting pins: reserve-before-call, commit on processed
 * or ambiguous outcomes, refund ONLY on provable non-processing.
 */
class QuotaAccountingTest {
    private fun error(reason: String, code: Int = 403) =
        YouTubeChatApi.ApiOutcome.Error(YouTubeChatApi.ApiError(code, reason, "m"))

    @Test fun successCommits() {
        assertEquals(
            QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.Ok(Unit))
        )
    }

    @Test fun transportAmbiguityCommitsConservatively() {
        // A timeout may have landed server-side: never refund.
        assertEquals(
            QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.TransportFailed)
        )
    }

    @Test fun processedApiErrorsCommit() {
        for (reason in listOf("authError", "forbidden", "invalidParameter", "notFound", "backendError")) {
            assertEquals(
                "reason $reason",
                QuotaAccounting.Settlement.COMMIT,
                QuotaAccounting.settle(error(reason))
            )
        }
        assertEquals(
            QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(error("exploded", 500))
        )
    }

    @Test fun provableNonProcessingRefunds() {
        for (reason in listOf("quotaExceeded", "dailyLimitExceeded", "rateLimitExceeded")) {
            assertEquals(
                "reason $reason",
                QuotaAccounting.Settlement.REFUND,
                QuotaAccounting.settle(error(reason, 403))
            )
            assertTrue(QuotaAccounting.isUnprocessed(reason))
        }
        assertFalse(QuotaAccounting.isUnprocessed("forbidden"))
    }

    @Test fun refundReturnsUnitsSameDayOnly() {
        val wall = 1_700_000_000_000L
        val afterSpend = DirectQuota.spend(null, wall, 152, DirectQuota.CONTROL_CAP)!!.second
        assertEquals(152, DirectQuota.spentToday(afterSpend, wall))
        val afterRefund = DirectQuota.refund(afterSpend, wall, 50)
        assertEquals(102, DirectQuota.spentToday(afterRefund, wall))
        // Floor at zero, never negative.
        val floored = DirectQuota.refund(afterRefund, wall, 500)
        assertEquals(0, DirectQuota.spentToday(floored, wall))
        // A rolled-over ledger is already zero: no-op, never throws.
        // Walk forward to the next PACIFIC day (DST-safe; the quota
        // resets midnight Pacific, not UTC).
        var nextDay = wall + 3_600_000L
        while (ChatQuotaLedger.dayKey(nextDay) == ChatQuotaLedger.dayKey(wall)) {
            nextDay += 3_600_000L
        }
        assertEquals(0, DirectQuota.spentToday(DirectQuota.refund(afterSpend, nextDay, 50), nextDay))
        assertEquals(
            0,
            DirectQuota.spentToday(DirectQuota.refund(null, wall, 10), wall)
        )
        assertEquals(
            152,
            DirectQuota.spentToday(DirectQuota.refund(afterSpend, wall, 0), wall)
        )
    }
}
