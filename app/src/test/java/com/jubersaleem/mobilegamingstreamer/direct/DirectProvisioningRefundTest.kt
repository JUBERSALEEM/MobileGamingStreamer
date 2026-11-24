package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P4 provisioning-settlement pins: provably unprocessed calls refund,
 * processed/ambiguous failures keep their charge.
 */
class DirectProvisioningRefundTest {
    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        override fun wallMs(): Long = 1_000L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
            handler("GET", url)

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? =
            handler("POST", url)

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? = handler("POST", url)
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)
    private fun apiError(code: Int, reason: String) = HttpTransport.Result(
        code,
        "{\"error\":{\"errors\":[{\"reason\":\"$reason\"}],\"message\":\"$reason happened\"}}"
    )

    private fun streamJson(id: String): String =
        "{\"id\":\"$id\",\"snippet\":{\"title\":\"S\"}," +
            "\"cdn\":{\"ingestionInfo\":{\"ingestionAddress\":\"rtmp://a.rtmp.youtube.com/live2\"," +
            "\"streamName\":\"key-$id\"}},\"status\":{}}"

    /**
     * Go-live-now contentDetails (auto-start on, monitor stream off),
     * matching what the app requests: insertBroadcast rejects a stored
     * monitor stream because the service only requests the LIVE
     * transition, so a monitor-enabled broadcast could never go live.
     */
    private fun broadcastJson(id: String, lifecycle: String, bound: String? = null): String =
        "{\"id\":\"$id\",\"snippet\":{\"title\":\"B\",\"description\":\"D\"}," +
            "\"status\":{\"lifeCycleStatus\":\"$lifecycle\",\"privacyStatus\":\"unlisted\"}," +
            "\"contentDetails\":{\"enableAutoStart\":true," +
            "\"monitorStream\":{\"enableMonitorStream\":false}" +
            (if (bound == null) "" else ",\"boundStreamId\":\"$bound\"") + "}}"

    @Test fun quotaRejectionRefundsTheRefusedCall() {
        val transport = FakeTransport { method, url ->
            when {
                method == "GET" && url.contains("/liveStreams") -> ok("{\"items\":[]}")
                else -> apiError(403, "quotaExceeded")
            }
        }
        var ledger = 0
        val outcome = DirectProvisioning.provision(
            transport, "tok", "T", "private", "2026-11-23T00:00:00Z",
            spend = { cost -> ledger += cost; true },
            refund = { cost -> ledger -= cost }
        )
        assertTrue(outcome is DirectProvisioning.Outcome.Failed)
        val failed = outcome as DirectProvisioning.Outcome.Failed
        // listStreams(1, committed) + insertStream(50, REFUNDED).
        assertEquals(1, ledger)
        assertEquals(1, failed.quotaSpent)
        assertEquals(DirectErrors.Kind.QUOTA, failed.failure.kind)
    }

    @Test fun processedErrorsKeepTheirCharge() {
        val transport = FakeTransport { method, url ->
            when {
                method == "GET" && url.contains("/liveStreams") -> ok("{\"items\":[]}")
                else -> apiError(403, "forbidden")
            }
        }
        var ledger = 0
        val outcome = DirectProvisioning.provision(
            transport, "tok", "T", "private", "2026-11-23T00:00:00Z",
            spend = { cost -> ledger += cost; true },
            refund = { cost -> ledger -= cost }
        )
        assertTrue(outcome is DirectProvisioning.Outcome.Failed)
        assertEquals(51, ledger)
        assertEquals(51, (outcome as DirectProvisioning.Outcome.Failed).quotaSpent)
    }

    @Test fun transportFailuresKeepTheirCharge() {
        val transport = FakeTransport { _, _ -> null }
        var ledger = 0
        val outcome = DirectProvisioning.provision(
            transport, "tok", "T", "private", "2026-11-23T00:00:00Z",
            spend = { cost -> ledger += cost; true },
            refund = { cost -> ledger -= cost }
        )
        assertTrue(outcome is DirectProvisioning.Outcome.Failed)
        // The ambiguous first call stays charged (conservative).
        assertEquals(1, ledger)
    }

    @Test fun successfulProvisioningSettlesNet() {
        val transport = FakeTransport { method, url ->
            when {
                method == "GET" && url.contains("/liveStreams") -> ok("{\"items\":[]}")
                method == "GET" && url.contains("/liveBroadcasts") -> ok("{\"items\":[]}")
                method == "POST" && url.contains("/liveStreams") -> ok(streamJson("s-new"))
                method == "POST" && url.contains("/liveBroadcasts/bind") ->
                    ok(broadcastJson("b-new", "ready", "s-new"))
                method == "POST" && url.contains("/liveBroadcasts") ->
                    ok(broadcastJson("b-new", "ready"))
                else -> null
            }
        }
        var ledger = 0
        val outcome = DirectProvisioning.provision(
            transport, "tok", "T", "private", "2026-11-23T00:00:00Z",
            spend = { cost -> ledger += cost; true },
            refund = { cost -> ledger -= cost }
        )
        assertTrue(outcome is DirectProvisioning.Outcome.Ok)
        assertEquals(152, ledger)
        assertEquals(152, (outcome as DirectProvisioning.Outcome.Ok).provisioned.quotaSpent)
    }
}
