package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.HttpTransport
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prompt §3.3: validate what YouTube actually STORED instead of
 * assuming every requested setting was applied.
 *
 * The insert asks for `enableAutoStart: true` + monitor stream off so
 * the broadcast goes live on ingest with no explicit transition. If
 * YouTube quietly stores the opposite (monitor stream on, auto-start
 * off) the broadcast can never leave `ready` on ingest — the
 * "stream runs, nothing is live" failure — and nothing in the old
 * code ever looked at the response.
 */
class BroadcastInsertValidationTest {

    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result?
    ) : HttpTransport {
        var lastPostBody = ""
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
            handler("GET", url)

        override fun postForm(
            url: String,
            fields: Map<String, String>
        ): HttpTransport.Result? = handler("POST", url)

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            lastPostBody = body
            return handler("POST", url)
        }
    }

    private fun broadcastResponse(
        lifecycle: String = "ready",
        autoStart: Boolean = true,
        monitorStream: Boolean = false,
        privacy: String = "private"
    ): String {
        return "{\"id\":\"b1\",\"snippet\":{\"title\":\"T\"}," +
            "\"status\":{\"lifeCycleStatus\":\"$lifecycle\",\"privacyStatus\":\"$privacy\"}," +
            "\"contentDetails\":{\"enableAutoStart\":$autoStart," +
            "\"monitorStream\":{\"enableMonitorStream\":$monitorStream}}}"
    }

    @Test
    fun insertStillRequestsGoLiveNowSettings() {
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(200, broadcastResponse())
        }
        YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z"
        )
        val body = transport.lastPostBody
        assertTrue("enableAutoStart must be requested", body.contains("\"enableAutoStart\":true"))
        assertTrue(
            "monitor stream must be turned off",
            body.contains("\"enableMonitorStream\":false")
        )
        assertTrue("recordFromStart", body.contains("\"recordFromStart\":true"))
        // Auto-stop stays off: the app ends the broadcast explicitly.
        assertTrue(
            "auto-stop must not be enabled",
            !body.contains("enableAutoStop")
        )
    }

    @Test
    fun appliedSettingsAreAccepted() {
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(200, broadcastResponse(autoStart = true, monitorStream = false))
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z"
        )
        assertTrue("expected Ok, got $outcome", outcome is YouTubeChatApi.ApiOutcome.Ok)
        val created = (outcome as YouTubeChatApi.ApiOutcome.Ok).value!!
        assertEquals("b1", created.id)
        assertTrue(created.autoStart)
        assertEquals(false, created.monitorStreamEnabled)
    }

    @Test
    fun silentlyRejectedSettingsFailInsteadOfCreatingAnUnstartableBroadcast() {
        // YouTube kept the monitor stream on and auto-start off: the
        // broadcast would sit at `testing` forever.
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(200, broadcastResponse(autoStart = false, monitorStream = true))
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z"
        )
        assertTrue(
            "an unstartable broadcast must not be reported as success",
            outcome is YouTubeChatApi.ApiOutcome.Error
        )
        val error = (outcome as YouTubeChatApi.ApiOutcome.Error).error
        assertEquals("ingestConfigRejected", error.reason)
        // And it reads as an actionable, retryable problem.
        val failure = DirectErrors.fromApi(error)
        assertEquals(DirectErrors.Kind.REQUEST, failure.kind)
        assertTrue("retry may help", failure.retryable)
        assertTrue(
            "the line must say what YouTube did: ${failure.message}",
            failure.message.contains("monitor stream", ignoreCase = true)
        )
    }

    @Test
    fun autoStartWithMonitorStreamIsStillUnstartable() {
        // Auto-start does NOT bypass the monitor stream: YouTube holds
        // a monitor-enabled broadcast at `testing` until it is
        // explicitly moved to live. This app requests LIVE directly
        // (never TESTING), so this pairing cannot go live on ingest and
        // must not be reported as success either.
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(200, broadcastResponse(autoStart = true, monitorStream = true))
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z"
        )
        assertTrue(
            "monitor stream blocks the direct LIVE transition used here",
            outcome is YouTubeChatApi.ApiOutcome.Error
        )
    }

    @Test
    fun missingContentDetailsIsNotTreatedAsContradiction() {
        // An older/odd payload with no contentDetails cannot contradict
        // anything: parse defaults apply and the insert succeeds.
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(
                200,
                "{\"id\":\"b1\",\"snippet\":{\"title\":\"T\"}," +
                    "\"status\":{\"lifeCycleStatus\":\"ready\"}}"
            )
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z"
        )
        assertTrue("expected Ok, got $outcome", outcome is YouTubeChatApi.ApiOutcome.Ok)
    }

    @Test
    fun apiErrorsStillPropagate() {
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(
                403,
                "{\"error\":{\"code\":403,\"errors\":[{\"reason\":\"liveStreamingNotEnabled\"}]}}"
            )
        }
        val outcome = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z"
        )
        val error = (outcome as YouTubeChatApi.ApiOutcome.Error).error
        assertEquals("liveStreamingNotEnabled", error.reason)
        assertEquals(DirectErrors.Kind.ELIGIBILITY, DirectErrors.fromApi(error).kind)
    }
    @Test fun managedStartupIsRequestedAndValidated() {
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(200, broadcastResponse(autoStart = false))
        }
        val result = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z", enableAutoStart = false)
        assertTrue(result is YouTubeChatApi.ApiOutcome.Ok)
        assertTrue(transport.lastPostBody.contains("\"enableAutoStart\":false"))
    }

    @Test fun explicitStartupModeContradictionFailsBeforeCaptureStarts() {
        val transport = FakeTransport { _, _ ->
            HttpTransport.Result(200, broadcastResponse(autoStart = true))
        }
        val result = YouTubeDirectApi.insertBroadcast(
            transport, "tok", "T", "d", "private", "2026-01-01T00:00:00Z", enableAutoStart = false)
        assertTrue(result is YouTubeChatApi.ApiOutcome.Error)
        assertEquals("startupModeRejected", (result as YouTubeChatApi.ApiOutcome.Error).error.reason)
    }
}
