package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaAccountingBehaviorTest {
    @Test fun processedApiErrorsKeepTheirReservation() {
        val outcome = YouTubeChatApi.ApiOutcome.Error(
            YouTubeChatApi.ApiError(403, "liveStreamingNotEnabled", "not enabled")
        )
        assertEquals(QuotaAccounting.Settlement.COMMIT, QuotaAccounting.settle(outcome))
    }

    @Test fun quotaAndRateReasonsDoNotRefundAnAttempt() {
        for (reason in listOf("quotaExceeded", "dailyLimitExceeded", "rateLimitExceeded")) {
            val outcome = YouTubeChatApi.ApiOutcome.Error(
                YouTubeChatApi.ApiError(403, reason, reason)
            )
            assertEquals(QuotaAccounting.Settlement.COMMIT, QuotaAccounting.settle(outcome))
        }
    }

    @Test fun transportFailureCommitsBecauseTheServerMayHaveProcessed() {
        assertEquals(QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.TransportFailed))
    }

    @Test fun successCommits() {
        assertEquals(QuotaAccounting.Settlement.COMMIT,
            QuotaAccounting.settle(YouTubeChatApi.ApiOutcome.Ok("ok")))
    }

    @Test fun provisioningRetainsEveryAttemptReservation() {
        val recorded = mutableListOf<Int>()
        val result = DirectProvisioning.provision(
            transport = object : com.jubersaleem.mobilegamingstreamer.chat.HttpTransport {
                override fun wallMs() = 1_000L
                override fun get(url: String, headers: Map<String, String>) =
                    com.jubersaleem.mobilegamingstreamer.chat.HttpTransport.Result(403,
                        "{\"error\":{\"errors\":[{\"reason\":\"quotaExceeded\"}]}}")
                override fun postForm(url: String, fields: Map<String, String>) = null
                override fun postJson(url: String, headers: Map<String, String>, body: String) = null
            },
            accessToken = "tok", title = "T", privacy = "private",
            scheduledStartIso = "2026-11-23T00:00:00Z",
            spend = { recorded += it; true }
        )
        assertTrue(result is DirectProvisioning.Outcome.Failed)
        assertEquals(listOf(1), recorded)
        assertEquals(1, (result as DirectProvisioning.Outcome.Failed).quotaSpent)
    }
}
