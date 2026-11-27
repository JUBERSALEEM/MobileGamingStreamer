package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaAccountingBehaviorTest {

    @Test
    fun processedApiError_commitsReservation() {
        val outcome = YouTubeChatApi.ApiOutcome.Error(
            YouTubeChatApi.ApiError(403, "liveStreamingNotEnabled", "not enabled")
        )
        assertEquals(QuotaAccounting.Settlement.COMMIT, QuotaAccounting.settle(outcome))
    }

    @Test
    fun quotaExceededRefundsBecauseRequestWasNotProcessed() {
        val outcome = YouTubeChatApi.ApiOutcome.Error(
            YouTubeChatApi.ApiError(403, "quotaExceeded", "quota exceeded")
        )
        assertEquals(QuotaAccounting.Settlement.REFUND, QuotaAccounting.settle(outcome))
        assertTrue(QuotaAccounting.isUnprocessed("quotaExceeded"))
        assertTrue(QuotaAccounting.isUnprocessed("dailyLimitExceeded"))
        assertTrue(QuotaAccounting.isUnprocessed("rateLimitExceeded"))
    }

    @Test
    fun transportFailureCommitsBecauseServerMayHaveProcessed() {
        assertEquals(
            QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.TransportFailed)
        )
    }

    @Test
    fun successCommits() {
        val outcome = YouTubeChatApi.ApiOutcome.Ok("ok")
        assertEquals(QuotaAccounting.Settlement.COMMIT, QuotaAccounting.settle(outcome))
    }

    @Test
    fun directQuotaRefundIsBoundedAndSafe() {
        var ledger: String? = null
        val spent = DirectQuota.spend(ledger, 1_000L, 100, DirectQuota.CONTROL_CAP)
        assertTrue(spent != null)
        ledger = spent!!.second
        assertEquals(100, DirectQuota.spentToday(ledger, 1_000L))

        ledger = DirectQuota.refund(ledger, 1_000L, 100)
        assertEquals(0, DirectQuota.spentToday(ledger, 1_000L))

        // Refund never goes negative and never throws on bad input.
        ledger = DirectQuota.refund(ledger, 1_000L, 500)
        assertEquals(0, DirectQuota.spentToday(ledger, 1_000L))
        val bad = DirectQuota.refund("not-json", 1_000L, 10)
        assertEquals(0, DirectQuota.spentToday(bad, 1_000L))
    }
}
