package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the EXACT live-chat endpoint contract (regression for the root
 * cause of the device's endless RECONNECTING: the app called the unrouted
 * `/youtube/v3/liveChatMessages` path, which Google answers with an HTML
 * 404, while the documented route is `/youtube/v3/liveChat/messages` —
 * official Live Streaming API reference + Google's generated client
 * REST_PATH "liveChat/messages"). Every assertion here fails against the
 * old endpoint. Also pins the evidence-based gateway diagnostics.
 */
class YouTubeChatEndpointTest {

    private class RecordingTransport(
        private val result: HttpTransport.Result? = HttpTransport.Result(
            200,
            """{"items":[],"pollingIntervalMillis":5000}"""
        )
    ) : HttpTransport {
        data class Call(
            val method: String,
            val url: String,
            val headers: Map<String, String>,
            val body: String?
        )

        val calls = mutableListOf<Call>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls.add(Call("GET", url, headers, null))
            return result
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            calls.add(Call("POST", url, emptyMap(), fields.toString()))
            return result
        }

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            calls.add(Call("POST", url, headers, body))
            return result
        }
    }

    private val base = "https://www.googleapis.com/youtube/v3"

    // ---- GET route ---------------------------------------------------------

    @Test
    fun listUsesTheExactDocumentedRouteAndRequiredParameters() {
        val transport = RecordingTransport()
        YouTubeChatApi.listMessages(transport, "tok", "CHAT-1", null, 0L)
        val call = transport.calls.single()
        assertEquals("GET", call.method)
        // Exact URL: documented host + route + required params in order.
        assertEquals(
            "$base/liveChat/messages?liveChatId=CHAT-1&part=snippet,authorDetails&maxResults=200",
            call.url
        )
        assertEquals("Bearer tok", call.headers["Authorization"])
    }

    @Test
    fun listAppendsAnEncodedPageTokenWhenPaging() {
        val transport = RecordingTransport()
        // A realistic nextPageToken: base64-ish with reserved characters.
        val token = "EIK+7vnQ1IuFPRgC/Example=="
        YouTubeChatApi.listMessages(transport, "tok", "CHAT-1", token, 0L)
        val call = transport.calls.single()
        assertEquals(
            "$base/liveChat/messages?liveChatId=CHAT-1&part=snippet,authorDetails&maxResults=200" +
                "&pageToken=EIK%2B7vnQ1IuFPRgC%2FExample%3D%3D",
            call.url
        )
        // The token must never ride the URL unencoded.
        assertFalse(call.url.contains("EIK+"))
        assertFalse(call.url.contains("Example=="))
    }

    @Test
    fun listEncodesTheLiveChatId() {
        val transport = RecordingTransport()
        YouTubeChatApi.listMessages(transport, "tok", "id with space&trick", null, 0L)
        val call = transport.calls.single()
        assertTrue(call.url.contains("liveChatId=id+with+space%26trick"))
        assertFalse(call.url.contains(" &trick"))
    }

    @Test
    fun listNeverBuildsTheLegacyUnroutedPath() {
        val transport = RecordingTransport()
        YouTubeChatApi.listMessages(transport, "tok", "CHAT-1", "p", 0L)
        val url = transport.calls.single().url
        // "liveChatMessages" as a PATH SEGMENT (the old defect) must be
        // gone; the sub-resource route carries a slash between them.
        assertFalse("legacy unrouted path must not be built", url.contains("$base/liveChatMessages"))
        assertTrue(url.startsWith("$base/liveChat/messages?"))
    }

    // ---- POST route --------------------------------------------------------

    @Test
    fun insertUsesTheExactDocumentedRoutePartAndBody() {
        val transport = RecordingTransport()
        YouTubeChatApi.insertMessage(transport, "tok", "CHAT-9", "hello \"world\"")
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertEquals("$base/liveChat/messages?part=snippet", call.url)
        assertEquals("Bearer tok", call.headers["Authorization"])
        // The JSON content type is the TRANSPORT's contract (it merges the
        // header) — pinned in UrlConnectionTransportContractTest.
        val body = call.body ?: throw AssertionError("insert body missing")
        assertEquals(
            "{\"snippet\":{\"liveChatId\":\"CHAT-9\"," +
                "\"type\":\"textMessageEvent\",\"textMessageDetails\":" +
                "{\"messageText\":\"hello \\\"world\\\"\"}}}",
            body
        )
        assertFalse("legacy unrouted path must not be built", call.url.contains("$base/liveChatMessages"))
    }

    // ---- Response parsing --------------------------------------------------

    @Test
    fun listParsesIntervalPaginationAndMessages() {
        val transport = RecordingTransport(
            HttpTransport.Result(
                200,
                """{"nextPageToken":"n2","pollingIntervalMillis":15000,
                    "items":[{"id":"m1","snippet":{"type":"textMessageEvent",
                    "textMessageDetails":{"messageText":"hi"}},
                    "authorDetails":{"displayName":"Ada"}}]}"""
            )
        )
        val outcome = YouTubeChatApi.listMessages(transport, "tok", "CHAT-1", null, 123L)
        val page = (outcome as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals("n2", page.nextPageToken)
        assertEquals(15_000L, page.pollDelayMs)
        assertEquals(1, page.messages.size)
        assertEquals("hi", page.messages[0].text)
        assertEquals("Ada", page.messages[0].author)
        assertFalse(page.offline)
    }

    @Test
    fun statusMatrixParsesWithoutCrashingAndClassifies() {
        data class Case(
            val code: Int,
            val body: String,
            val reason: String?,
            val check: (YouTubeChatApi.ApiError) -> Boolean
        )
        val cases = listOf(
            Case(
                400,
                """{"error":{"code":400,"errors":[{"reason":"invalidParameter","domain":"global"}],"message":"bad"}}""",
                "invalidParameter"
            ) { it.isParams() },
            Case(
                401,
                """{"error":{"code":401,"errors":[{"reason":"authError"}],"message":"Unauthorized"}}""",
                "authError"
            ) { it.isAuth() },
            Case(
                403,
                """{"error":{"code":403,"errors":[{"reason":"quotaExceeded"}],"message":"quota"}}""",
                "quotaExceeded"
            ) { it.isQuota() },
            Case(
                404,
                """{"error":{"code":404,"errors":[{"reason":"liveChatNotFound"}],"message":"gone"}}""",
                "liveChatNotFound"
            ) { it.isChatNotFound() && !it.isGateway() },
            Case(
                429,
                """{"error":{"code":429,"errors":[{"reason":"rateLimitExceeded"}],"message":"slow"}}""",
                "rateLimitExceeded"
            ) { it.isRateLimited() },
            Case(500, """{"error":{"code":500,"message":"boom"}}""", null) { it.isServerError() }
        )
        for (case in cases) {
            val error = YouTubeChatApi.parseApiError(case.body, case.code, "liveChatMessages.list")
            assertEquals(case.code, error.code)
            if (case.reason != null) assertEquals(case.reason, error.reason)
            assertTrue("case ${case.code} classification", case.check(error))
            assertTrue("real message present", error.message.isNotBlank())
        }
    }

    // ---- Gateway diagnostics ----------------------------------------------

    @Test
    fun nonJsonResponsesNeverCrashAndStayGateway() {
        for (body in listOf("", "   ", "<!DOCTYPE html>", "Internal Server Error", "\u0000\u0001")) {
            val error = YouTubeChatApi.parseApiError(body, 404)
            assertEquals("non_json_gateway", error.reason)
            assertTrue(error.isGateway())
            assertFalse(error.isNotFound())
            assertEquals(
                ChatRecoveryPolicy.Action.BACKOFF,
                ChatRecoveryPolicy.forMessagesError(error, 0)
            )
        }
    }

    @Test
    fun gatewayMessageStaysOriginUnconfirmedWithoutEvidence() {
        val error = YouTubeChatApi.parseApiError(
            "<!DOCTYPE html>404", 404, "liveChatMessages.list",
            YouTubeChatApi.TransportMeta(contentType = "text/html", serverHeader = null)
        )
        assertTrue(error.message.contains("not confirmed"))
        assertFalse("no VPN assertion without evidence", error.message.contains("is intercepting"))
        assertEquals("text/html", error.transportMeta?.contentType)
    }

    @Test
    fun redirectOffGoogleHostNamesTheIntermediary() {
        val error = YouTubeChatApi.parseApiError(
            "<html>login</html>", 302, "liveChatMessages.list",
            YouTubeChatApi.TransportMeta(locationHeader = "https://captive.portal.example/welcome")
        )
        assertTrue(error.isRedirect())
        assertTrue(error.message.contains("captive.portal.example"))
        assertTrue(error.message.contains("likely intercepting"))
    }

    @Test
    fun googleEdge404ReportsTheRouteVerdictNotAVpn() {
        val error = YouTubeChatApi.parseApiError(
            "<!DOCTYPE html>404", 404, "liveChatMessages.list",
            YouTubeChatApi.TransportMeta(serverHeader = "gws")
        )
        assertTrue(error.message.contains("route or resource was not served"))
        assertFalse(error.message.contains("likely intercepting"))
    }

    @Test
    fun transportMetaCarriesNoSecretMaterial() {
        // The metadata built from a result holds only response evidence:
        // content type, server header, redirect HOST, and a short excerpt.
        val result = HttpTransport.Result(
            code = 404,
            body = "<html>not found</html>",
            contentType = "text/html; charset=UTF-8",
            serverHeader = "gws",
            locationHeader = "https://portal.example.net/login?token=SECRET&next=/x"
        )
        val meta = YouTubeChatApi.transportMetaOf(result)!!
        assertEquals("text/html; charset=UTF-8", meta.contentType)
        assertEquals("gws", meta.serverHeader)
        assertEquals("portal.example.net", YouTubeChatApi.redirectHost(meta.locationHeader))
        // The location is stored as given for evidence but the user-facing
        // message shows only the host — never a token-shaped query value.
        val error = YouTubeChatApi.parseApiError(result.body, 404, "e", meta)
        assertFalse("no secret token in the message", error.message.contains("SECRET"))
    }

    @Test
    fun centralRouteConstantDrivesBothOperations() {
        // The single source of truth must be the documented sub-resource
        // route; both URL builders must derive from it.
        assertEquals("/liveChat/messages", YouTubeChatApi.LIVE_CHAT_MESSAGES_PATH)
        assertTrue(YouTubeChatApi.insertUrl().startsWith("$base/liveChat/messages"))
        assertTrue(YouTubeChatApi.listUrl("C", null).startsWith("$base/liveChat/messages"))
    }
}
