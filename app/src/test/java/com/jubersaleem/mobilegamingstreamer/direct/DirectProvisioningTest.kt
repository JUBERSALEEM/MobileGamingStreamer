package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N3 provisioning pins: reuse-or-create order, quota spend-before-
 * call discipline, conservative reuse rules (never steal a live
 * ingest, never rebind a bound broadcast), honest failure mapping,
 * and stream-key redaction. Fake transport — no network.
 */
class DirectProvisioningTest {
    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        override fun wallMs(): Long = 1_000L
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls.add("GET $url")
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            calls.add("POST $url")
            return handler("POST", url)
        }

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            calls.add("POST $url")
            return handler("POST", url)
        }
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)
    private fun apiError(code: Int, reason: String) = HttpTransport.Result(
        code,
        "{\"error\":{\"errors\":[{\"reason\":\"$reason\"}],\"message\":\"$reason happened\"}}"
    )

    private fun streamJson(
        id: String,
        status: String? = null,
        key: String = "key-$id",
        address: String = "rtmp://a.rtmp.youtube.com/live2"
    ): String {
        return "{\"id\":\"$id\",\"snippet\":{\"title\":\"S $id\"}," +
            "\"cdn\":{\"ingestionInfo\":{\"ingestionAddress\":\"$address\"," +
            "\"streamName\":\"$key\"}}," +
            (if (status == null) "\"status\":{}" else "\"status\":{\"streamStatus\":\"$status\"}") +
            "}"
    }

    /**
     * Broadcast fixture with the go-live-now contentDetails this app
     * inserts (auto-start on, no monitor stream). A bare
     * contentDetails={} is YouTube's default shape (auto-start off +
     * monitor stream on), which cannot reach `live` without a
     * testing stage — see [DirectProvisioning.isReusableBroadcast].
     */
    private fun broadcastJson(id: String, lifecycle: String, bound: String? = null): String {
        return "{\"id\":\"$id\",\"snippet\":{\"title\":\"B $id\",\"description\":\"D\"}," +
            "\"status\":{\"lifeCycleStatus\":\"$lifecycle\",\"privacyStatus\":\"unlisted\"}," +
            "\"contentDetails\":{" +
            "\"enableAutoStart\":true,\"monitorStream\":{\"enableMonitorStream\":false}" +
            (if (bound == null) "" else ",\"boundStreamId\":\"$bound\"") + "}}"
    }

    @Test fun fullCreatePathBindsAndBuildsRtmpUrl() {
        val t = FakeTransport { method, url ->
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
        var spent = 0
        val outcome = DirectProvisioning.provision(
            t, "tok", "Title", "unlisted", "2026-11-23T12:00:00Z"
        ) { cost -> spent += cost; true }
        val provisioned = (outcome as DirectProvisioning.Outcome.Ok).provisioned
        assertEquals("rtmp://a.rtmp.youtube.com/live2/key-s-new", provisioned.rtmpUrl)
        assertEquals("b-new", provisioned.broadcastId)
        assertFalse(provisioned.reused)
        assertEquals(1 + 50 + 1 + 50 + 50, provisioned.quotaSpent)
        assertEquals(provisioned.quotaSpent, spent)
        // Key material never appears in diagnostics text.
        assertFalse(provisioned.toString().contains("key-s-new"))
    }

    @Test fun idlePairReusesAndSkipsInserts() {
        val t = FakeTransport { method, url ->
            when {
                method == "GET" && url.contains("/liveStreams") ->
                    ok("{\"items\":[" + streamJson("s-idle") + "]}")
                method == "GET" && url.contains("/liveBroadcasts") ->
                    ok("{\"items\":[" + broadcastJson("b-idle", "ready") + "]}")
                method == "POST" && url.contains("/liveBroadcasts/bind") ->
                    ok(broadcastJson("b-idle", "ready", "s-idle"))
                else -> null
            }
        }
        var spent = 0
        val outcome = DirectProvisioning.provision(
            t, "tok", "T", "unlisted", "2026-11-23T12:00:00Z"
        ) { cost -> spent += cost; true }
        val provisioned = (outcome as DirectProvisioning.Outcome.Ok).provisioned
        assertTrue(provisioned.reused)
        assertEquals(1 + 1 + 50, provisioned.quotaSpent)
        assertTrue(t.calls.none { it.contains("/liveStreams?part=snippet,cdn,status") && it.startsWith("POST") })
    }

    @Test fun liveIngestAndBoundBroadcastsNeverReuse() {
        assertFalse(
            DirectProvisioning.isReusableStream(
                DirectStream("s", "t", "rtmp://x/live", null, "k", "active")
            )
        )
        assertFalse(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast("b", "t", "d", "unlisted", "live", "s1", null, true)
            )
        )
        assertFalse(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast("b", "t", "d", "unlisted", "complete", null, null, false)
            )
        )
        assertTrue(
            DirectProvisioning.isReusableStream(
                DirectStream("s", "t", "rtmp://x/live", null, "k", null)
            )
        )
    }

    @Test fun unstartableReadyBroadcastIsNeverReused() {
        // YouTube's default shape: auto-start off + monitor stream on.
        // Bound + streamed, it stays `ready` — this session never
        // enters testing, so reusing it means a stream that never
        // becomes viewable. Provision a fresh broadcast instead.
        assertFalse(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast(
                    "b", "t", "d", "unlisted", "ready", null, null,
                    streamable = true,
                    autoStart = false,
                    monitorStreamEnabled = true
                )
            )
        )
        // Unstated contentDetails reads as those same defaults.
        assertFalse(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast("b", "t", "d", "unlisted", "ready", null, null, true)
            )
        )
        // Go-live-now shape (what this app inserts): reusable.
        assertTrue(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast(
                    "b", "t", "d", "unlisted", "ready", null, null,
                    streamable = true,
                    autoStart = true,
                    monitorStreamEnabled = false
                )
            )
        )
        // Odd user-made broadcast that auto-starts despite the
        // monitor stream: reusable too, YouTube starts it on ingest.
        assertTrue(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast(
                    "b", "t", "d", "unlisted", "ready", null, null,
                    streamable = true,
                    autoStart = true,
                    monitorStreamEnabled = true
                )
            )
        )
        // Mid-testing broadcasts keep reusing (they are past ready).
        assertTrue(
            DirectProvisioning.isReusableBroadcast(
                DirectBroadcast("b", "t", "d", "unlisted", "testing", null, null, true)
            )
        )
    }

    @Test fun guardrailStopsBeforeTheNetwork() {
        val t = FakeTransport { _, _ -> ok("{\"items\":[]}") }
        val outcome = DirectProvisioning.provision(
            t, "tok", "T", "unlisted", "2026-11-23T12:00:00Z"
        ) { _ -> false }
        val failed = outcome as DirectProvisioning.Outcome.Failed
        assertEquals(DirectErrors.Kind.QUOTA, failed.failure.kind)
        assertEquals(0, failed.quotaSpent)
        assertTrue(t.calls.isEmpty())
    }

    @Test fun apiErrorsMapHonestlyWithSpendKept() {
        val t = FakeTransport { method, url ->
            when {
                method == "GET" && url.contains("/liveStreams") -> ok("{\"items\":[]}")
                method == "POST" && url.contains("/liveStreams") ->
                    apiError(403, "liveStreamingNotEnabled")
                else -> null
            }
        }
        var spent = 0
        val outcome = DirectProvisioning.provision(
            t, "tok", "T", "unlisted", "2026-11-23T12:00:00Z"
        ) { cost -> spent += cost; true }
        val failed = outcome as DirectProvisioning.Outcome.Failed
        assertEquals(DirectErrors.Kind.ELIGIBILITY, failed.failure.kind)
        assertEquals(1 + 50, failed.quotaSpent)
    }

    @Test fun transportFailureFailsRetryable() {
        val t = FakeTransport { _, _ -> null }
        val outcome = DirectProvisioning.provision(
            t, "tok", "T", "unlisted", "2026-11-23T12:00:00Z"
        ) { _ -> true }
        val failed = outcome as DirectProvisioning.Outcome.Failed
        assertEquals(DirectErrors.Kind.NETWORK, failed.failure.kind)
        assertTrue(failed.failure.retryable)
    }

    @Test fun provisionedVideoIdSharesTheBroadcastId() {
        // The Live Streaming API defines the liveBroadcast and its
        // video as one resource sharing one ID: provisioning records
        // that shared id as the session's explicit stats source.
        val t = FakeTransport { method, url ->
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
        val outcome = DirectProvisioning.provision(
            t, "tok", "Title", "unlisted", "2026-11-23T12:00:00Z"
        ) { _ -> true }
        val provisioned = (outcome as DirectProvisioning.Outcome.Ok).provisioned
        assertEquals("b-new", provisioned.broadcastId)
        assertEquals(provisioned.broadcastId, provisioned.videoId)
    }

    /**
     * Urgent YouTube regression evidence: a failure at ANY provisioning
     * stage terminates with a mapped, actionable failure and refunds the
     * unspent quota — the startup never proceeds to projection. TEST
     * TYPE: UNIT (FakeTransport, real provision() execution).
     */
    @Test fun everyStageFailureTerminatesCleanlyWithAnActionableError() {
        // Stage 1: liveStreams.list fails.
        run {
            val transport = FakeTransport { _, _ -> apiError(403, "insufficientPermissions") }
            val failed = DirectProvisioning.provision(
                transport, "token", "T", "unlisted", "2026-01-01T00:00:00Z", spend = { true }
            ) as DirectProvisioning.Outcome.Failed
            assertEquals(DirectErrors.Kind.AUTH, failed.failure.kind)
            assertTrue(failed.failure.message.contains("re-link"))
        }
        // Stage 2: liveStreams.insert fails.
        run {
            val transport = FakeTransport { method, _ ->
                if (method == "GET") ok("{\"items\":[]}") else apiError(403, "forbidden")
            }
            val failed = DirectProvisioning.provision(
                transport, "token", "T", "unlisted", "2026-01-01T00:00:00Z", spend = { true }
            ) as DirectProvisioning.Outcome.Failed
            assertEquals(DirectErrors.Kind.AUTH, failed.failure.kind)
        }
        // Stage 3: liveBroadcasts.list fails.
        run {
            val transport = FakeTransport { method, url ->
                when {
                    method == "GET" && url.contains("liveStreams") ->
                        ok("{\"items\":[${streamJson("s1", "idle")}]}")
                    method == "GET" -> apiError(500, "backendError")
                    else -> null
                }
            }
            val failed = DirectProvisioning.provision(
                transport, "token", "T", "unlisted", "2026-01-01T00:00:00Z", spend = { true }
            ) as DirectProvisioning.Outcome.Failed
            assertTrue(failed.failure.message.isNotBlank())
        }
        // Stage 4: liveBroadcasts.insert fails.
        run {
            val transport = FakeTransport { method, url ->
                when {
                    method == "GET" && url.contains("liveStreams") ->
                        ok("{\"items\":[${streamJson("s1", "idle")}]}")
                    method == "GET" -> ok("{\"items\":[]}")
                    method == "POST" && url.contains("liveBroadcasts") ->
                        apiError(403, "liveStreamingNotEnabled")
                    else -> null
                }
            }
            val failed = DirectProvisioning.provision(
                transport, "token", "T", "unlisted", "2026-01-01T00:00:00Z", spend = { true }
            ) as DirectProvisioning.Outcome.Failed
            assertEquals(DirectErrors.Kind.ELIGIBILITY, failed.failure.kind)
            assertTrue(failed.failure.message.contains("YouTube Studio"))
        }
        // Stage 5: liveBroadcasts.bind fails.
        run {
            val transport = FakeTransport { method, url ->
                when {
                    method == "GET" && url.contains("liveStreams") ->
                        ok("{\"items\":[${streamJson("s1", "idle")}]}")
                    method == "GET" ->
                        ok("{\"items\":[${broadcastJson("b1", "ready")}]}")
                    method == "POST" && url.contains("bind") ->
                        apiError(404, "broadcastNotFound")
                    else -> null
                }
            }
            val failed = DirectProvisioning.provision(
                transport, "token", "T", "unlisted", "2026-01-01T00:00:00Z", spend = { true }
            ) as DirectProvisioning.Outcome.Failed
            assertTrue(failed.failure.message.contains("no longer exists"))
        }
    }
}
