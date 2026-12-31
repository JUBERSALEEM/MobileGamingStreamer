package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The local guardrail retains attempted-call reservations conservatively. */
class QuotaAccountingTest {
    private fun error(reason: String, code: Int = 403) =
        YouTubeChatApi.ApiOutcome.Error(YouTubeChatApi.ApiError(code, reason, "m"))

    @Test fun successfulAndAmbiguousCallsKeepTheirReservation() {
        assertEquals(QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.Ok(Unit)))
        assertEquals(QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.TransportFailed))
    }

    @Test fun apiReasonStringsAreNotRefundEvidence() {
        for (reason in listOf("authError", "forbidden", "invalidParameter", "notFound",
            "backendError", "quotaExceeded", "dailyLimitExceeded", "rateLimitExceeded")) {
            assertEquals("reason $reason", QuotaAccounting.Settlement.COMMIT,
                QuotaAccounting.settle(error(reason)))
        }
        assertEquals(QuotaAccounting.Settlement.COMMIT, QuotaAccounting.settle(error("exploded", 500)))
    }

    @Test fun localRefusalDoesNotReserveAndAttemptedReservationRemains() {
        val wall = 1_700_000_000_000L
        val attempted = DirectQuota.spend(null, wall, 152, DirectQuota.CONTROL_CAP)!!.second
        assertEquals(152, DirectQuota.spentToday(attempted, wall))
        assertEquals(QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.TransportFailed))
        assertEquals(152, DirectQuota.spentToday(attempted, wall))
        assertNull(DirectQuota.spend(attempted, wall, 500, DirectQuota.CONTROL_CAP))
    }

    @Test fun rolloverResetsTheLocalBucketWithoutRefundLogic() {
        val wall = 1_700_000_000_000L
        val attempted = DirectQuota.spend(null, wall, 25, DirectQuota.CONTROL_CAP)!!.second
        var nextDay = wall + 3_600_000L
        while (ChatQuotaLedger.dayKey(nextDay) == ChatQuotaLedger.dayKey(wall)) nextDay += 3_600_000L
        assertEquals(0, DirectQuota.spentToday(attempted, nextDay))
        assertTrue(DirectQuota.spend(attempted, nextDay, 1, DirectQuota.CONTROL_CAP) != null)
    }
}
