package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N1 YouTube Direct control-plane pins: the full
 * list → create → bind → transition lifecycle against a fake
 * transport, the single-filter list discipline (Phase-1 lesson),
 * client-side eligibility, stream-key redaction, and honest API
 * error propagation. No network, no Play services.
 */
class YouTubeDirectApiTest {

    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        var lastPostBody = ""
        override fun wallMs(): Long = System.currentTimeMillis()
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
            lastPostBody = body
            return handler("POST", url)
        }
    }

    @Test fun exactBoundStreamStatusRead() {
        val transport = FakeTransport { _, url ->
            assertTrue(url.contains("/liveStreams?part=status&id=bound-1"))
            HttpTransport.Result(200, """{"items":[{"status":{"streamStatus":"active"}}]}""")
        }
        val result = YouTubeDirectApi.getStreamStatus(transport, "token", "bound-1")
        assertTrue(result is YouTubeChatApi.ApiOutcome.Ok)
        assertEquals("active", (result as YouTubeChatApi.ApiOutcome.Ok).value)
    }

    @Test fun missingBoundStreamIsNotActive() {
        val transport = FakeTransport { _, _ -> HttpTransport.Result(200, """{"items":[]}""") }
        val result = YouTubeDirectApi.getStreamStatus(transport, "token", "missing")
        assertTrue(result is YouTubeChatApi.ApiOutcome.Ok)
        assertEquals(null, (result as YouTubeChatApi.ApiOutcome.Ok).value)
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    /**
     * Broadcast fixture. It carries the go-live-now contentDetails the
     * app actually requests (auto-start on, monitor stream OFF):
     * insertBroadcast now REJECTS a stored monitor stream because the
     * service only ever requests the LIVE transition directly, so a
     * monitor-enabled broadcast could never go live. A bare
     * `contentDetails: {}` therefore reads as unstartable and would
     * make an insert look failed.
     */
    private fun broadcastJson(
        id: String,
        lifecycle: String,
        bound: String? = null,
        privacy: String = "unlisted"
    ): String {
        return "{\"id\":\"$id\",\"snippet\":{\"title\":\"T $id\"," +
            "\"description\":\"D\",\"scheduledStartTime\":\"2026-11-23T12:00:00Z\"}," +
            "\"status\":{\"lifeCycleStatus\":\"$lifecycle\",\"privacyStatus\":\"$privacy\"}," +
            "\"contentDetails\":{\"enableAutoStart\":true," +
            "\"monitorStream\":{\"enableMonitorStream\":false}" +
            (if (bound == null) "" else ",\"boundStreamId\":\"$bound\"") + "}}"
    }

    @Test fun listUsesSingleFilterAndKeepsStreamable() {
        val transport = FakeTransport { _, url ->
            check("mine=true" in url) { "missing mine filter: $url" }
            check("broadcastStatus" !in url) { "forbidden status filter: $url" }
            ok(
                "{\"items\":[" +
                    broadcastJson("b-live", "live", "s1") + "," +
                    broadcastJson("b-ready", "ready") + "," +
                    broadcastJson("b-done", "complete") + "," +
                    broadcastJson("b-revoked", "revoked") +
                    "]}"
            )
        }
        val outcome = YouTubeDirectApi.listBroadcasts(transport, "tok")
        val kept = (outcome as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals(listOf("b-live", "b-ready"), kept.map { it.id })
        assertEquals("s1", kept[0].boundStreamId)
        assertTrue(kept.all { it.streamable })
    }

    @Test fun listCanReturnEverything() {
        val transport = FakeTransport { _, _ ->
            ok("{\"items\":[" + broadcastJson("b-done", "complete") + "]}")
        }
        val outcome = YouTubeDirectApi.listBroadcasts(transport, "tok", streamableOnly = false)
        val kept = (outcome as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals(1, kept.size)
        assertFalse(kept[0].streamable)
    }

    @Test fun insertBroadcastPostsPartsAndParses() {
        val transport = FakeTransport { method, url ->
            if (method == "POST") {
                check("part=snippet,status,contentDetails" in url) { url }
                ok(broadcastJson("b-new", "ready", privacy = "private"))
            } else {
                HttpTransport.Result(404, "{}")
            }
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "My stream", "Desc", "bogus-privacy", "2026-11-23T12:00:00Z"
        )
        val created = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("b-new", created.id)
        assertEquals("private", created.privacy)
        assertTrue(transport.lastPostBody.contains("2026-11-23T12:00:00Z"))
        assertTrue(transport.lastPostBody.contains("\"privacyStatus\":\"private\""))
    }

    @Test fun insertBroadcastDeclaresNotMadeForKids() {
        // The API 400s an insert without selfDeclaredMadeForKids;
        // false keeps live chat enabled on the app's gaming streams.
        val transport = FakeTransport { method, _ ->
            if (method == "POST") ok(broadcastJson("b-kids", "ready")) else HttpTransport.Result(404, "{}")
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "D", "public", "2026-11-23T12:00:00Z"
        )
        assertTrue(outcome is YouTubeChatApi.ApiOutcome.Ok)
        assertTrue(
            "insert must self-declare made-for-kids status or the API 400s",
            transport.lastPostBody.contains("\"selfDeclaredMadeForKids\":false")
        )
    }

    @Test fun listStreamsParsesIngestion() {
        val transport = FakeTransport { _, _ ->
            ok(
                "{\"items\":[{\"id\":\"s1\",\"snippet\":{\"title\":\"Main\"}," +
                    "\"cdn\":{\"ingestionInfo\":{\"ingestionAddress\":" +
                    "\"rtmp://a.rtmp.youtube.com/live2\"," +
                    "\"backupIngestionAddress\":\"rtmp://b.rtmp.youtube.com/live2?backup=1\"," +
                    "\"streamName\":\"sekret-key\"}}," +
                    "\"status\":{\"streamStatus\":\"ready\"}}]}"
            )
        }
        val outcome = YouTubeDirectApi.listStreams(transport, "tok")
        val streams = (outcome as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals(1, streams.size)
        assertEquals("rtmp://a.rtmp.youtube.com/live2", streams[0].ingestionAddress)
        assertEquals("rtmp://b.rtmp.youtube.com/live2?backup=1", streams[0].backupAddress)
        assertEquals("sekret-key", streams[0].streamKey)
        // Key material never leaks through toString/diagnostics.
        assertFalse(streams[0].toString().contains("sekret-key"))
        assertTrue(streams[0].toString().contains("<redacted>"))
    }

    @Test fun insertStreamMintsIngestion() {
        val transport = FakeTransport { method, _ ->
            if (method == "POST") {
                ok(
                    "{\"id\":\"s9\",\"snippet\":{\"title\":\"Fresh\"}," +
                        "\"cdn\":{\"ingestionInfo\":{\"ingestionAddress\":" +
                        "\"rtmp://a.rtmp.youtube.com/live2\",\"streamName\":\"k9\"}}}"
                )
            } else {
                HttpTransport.Result(404, "{}")
            }
        }
        val outcome = YouTubeDirectApi.insertStream(transport, "tok", "Fresh")
        val stream = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("s9", stream.id)
        assertEquals("rtmp://a.rtmp.youtube.com/live2", stream.ingestionAddress)
        assertEquals("k9", stream.streamKey)
        assertTrue(transport.lastPostBody.contains("\"ingestionType\":\"rtmp\""))
    }

    @Test fun bindBroadcastWiresIdsAndParsesBound() {
        val transport = FakeTransport { _, url ->
            check("id=b1" in url && "streamId=s1" in url) { url }
            ok(broadcastJson("b1", "ready", "s1"))
        }
        val outcome = YouTubeDirectApi.bindBroadcast(transport, "tok", "b1", "s1")
        val bound = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("s1", bound.boundStreamId)
    }

    @Test fun transitionPostsStatusAndRejectsUnknownLocally() {
        val transport = FakeTransport { _, url ->
            check("broadcastStatus=live" in url) { url }
            ok("{\"status\":{\"lifeCycleStatus\":\"live\"}}")
        }
        val outcome = YouTubeDirectApi.transitionBroadcast(transport, "tok", "b1", "live")
        assertEquals("live", (outcome as YouTubeChatApi.ApiOutcome.Ok).value)
        val bad = YouTubeDirectApi.transitionBroadcast(transport, "tok", "b1", "explode")
        assertTrue(bad is YouTubeChatApi.ApiOutcome.Error)
        // The invalid call never touched the wire.
        assertEquals(1, transport.calls.size)
    }

    @Test fun getBroadcastParsesSingleResource() {
        val transport = FakeTransport { _, url ->
            check("id=b7" in url) { url }
            ok(broadcastJson("b7", "testing", "s2"))
        }
        val outcome = YouTubeDirectApi.getBroadcast(transport, "tok", "b7")
        val current = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("testing", current.lifeCycleStatus)
        assertEquals("s2", current.boundStreamId)
    }

    @Test fun apiErrorsPropagateHonestly() {
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(
                403,
                "{\"error\":{\"code\":403,\"message\":\"The channel is not enabled.\"," +
                    "\"errors\":[{\"reason\":\"liveStreamingNotEnabled\"}]}}"
            )
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "D", "private", "2026-11-23T12:00:00Z"
        )
        val error = (outcome as YouTubeChatApi.ApiOutcome.Error).error
        assertEquals("liveStreamingNotEnabled", error.reason)
        assertFalse(error.isAuth())
        assertFalse(error.isQuota())
    }

    @Test fun quotaCostsArePinned() {
        // Documented Data API values: list calls are cheap, every
        // Official Quota Calculator (2026-11): every Live Streaming
        // write — liveStreams.insert, liveBroadcasts.insert, .bind,
        // .transition — costs ONE unit; reads stay at 1; the 50-unit
        // write pricing is retired (videos.update/thumbnails.set keep
        // their separate 50). Call sites spend these BEFORE calling.
        assertEquals(1, YouTubeDirectApi.COST_LIST)
        assertEquals(1, YouTubeDirectApi.COST_INSERT)
        assertEquals(1, YouTubeDirectApi.COST_BIND)
        assertEquals(1, YouTubeDirectApi.COST_TRANSITION)
    }
}
