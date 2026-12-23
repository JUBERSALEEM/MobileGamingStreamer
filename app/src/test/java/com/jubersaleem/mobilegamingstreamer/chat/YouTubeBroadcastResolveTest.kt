package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OAuth-repair regression: the live `incompatibleParameters` outage was
 * a request-shape bug (`mine=true` combined with `broadcastStatus=` —
 * YouTube's list filters are alternatives), not an auth failure. These
 * pin the single-filter resolve, the client-side liveness pick, the
 * channel identity fetch, the honest params-error line, and the
 * failed-grant retry path. No network, no Play services.
 */
class YouTubeBroadcastResolveTest {

    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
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
            return handler("POST", url)
        }
    }

    private class FakeSupplier(var auth: SilentAuth = SilentAuth.Granted("tok")) : YouTubeTokenSupplier {
        var drops = 0
        override fun authorizeSilently(): SilentAuth = auth
        override fun dropCached(accessToken: String) {
            drops++
        }
    }

    private class RepeatedChatNotFoundStream : YouTubeChatStream {
        @Volatile override var open = false
        val starts = AtomicInteger()

        override fun start(token: String, chatId: String, pageToken: String?) {
            starts.incrementAndGet()
            open = true
        }

        override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? =
            if (open) {
                YouTubeChatApi.ApiOutcome.Error(
                    YouTubeChatApi.ApiError(
                        404,
                        "liveChatNotFound",
                        "Live chat not found.",
                        "liveChatMessages.streamList"
                    )
                )
            } else {
                null
            }

        override fun close() {
            open = false
        }
    }

    private class FakeHost : ChatSessionHost {
        val events = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        val notes = LinkedBlockingQueue<Triple<ChatProviderId, String, String>>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun elapsedMs(): Long = System.currentTimeMillis()
        override fun postMessage(message: ChatMessage) {}
        override fun postSend(send: ChatSend) {}
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {
            events.offer(state to (reason ?: ""))
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {
            notes.offer(Triple(provider, key, value))
        }
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    private fun paramsError() = HttpTransport.Result(
        400,
        "{\"error\":{\"code\":400,\"message\":\"p\",\"errors\":[{\"reason\":\"incompatibleParameters\"}]}}"
    )

    @Test
    fun resolveUsesExactlyOneFilter() {
        val transport = FakeTransport(handler = { _, _ -> ok("{\"items\":[]}") })
        YouTubeChatApi.resolveLiveChatId(transport, "tok")
        assertEquals(1, transport.calls.size)
        val url = transport.calls.single()
        assertTrue("must filter by mine", url.contains("mine=true"))
        assertFalse("must not combine broadcastStatus (400 incompatibleParameters)", url.contains("broadcastStatus"))
        assertTrue("needs status for the liveness pick", url.contains("part=snippet,status"))
    }

    @Test
    fun resolvePrefersLiveThenLiveStartingThenAnyChatId() {
        val body = "{\"items\":[" +
            "{\"snippet\":{\"liveChatId\":\"chat-ready\"},\"status\":{\"lifeCycleStatus\":\"ready\"}}," +
            "{\"snippet\":{\"liveChatId\":\"chat-live\"},\"status\":{\"lifeCycleStatus\":\"live\"}}," +
            "{\"snippet\":{\"liveChatId\":\"chat-starting\"},\"status\":{\"lifeCycleStatus\":\"liveStarting\"}}" +
            "]}"
        val transport = FakeTransport(handler = { _, _ -> ok(body) })
        val live = YouTubeChatApi.resolveLiveChatId(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertEquals("chat-live", live.value)

        val noLive = "{\"items\":[" +
            "{\"snippet\":{\"liveChatId\":\"chat-ready\"},\"status\":{\"lifeCycleStatus\":\"ready\"}}," +
            "{\"snippet\":{\"liveChatId\":\"chat-starting\"},\"status\":{\"lifeCycleStatus\":\"liveStarting\"}}" +
            "]}"
        transport.handler = { _, _ -> ok(noLive) }
        val starting = YouTubeChatApi.resolveLiveChatId(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertEquals("chat-starting", starting.value)
    }

    @Test
    fun resolveAcceptsChatIdWithoutStatusAndEmptyAsNone() {
        // Older payloads/mocks omit status: the id alone is enough
        // (YouTube only attaches it to active broadcasts).
        val transport = FakeTransport(handler = { _, _ ->
            ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"}}]}")
        })
        val found = YouTubeChatApi.resolveLiveChatId(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertEquals("chat9", found.value)
        transport.handler = { _, _ -> ok("{\"items\":[]}") }
        val none = YouTubeChatApi.resolveLiveChatId(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertNull(none.value)
        transport.handler = { _, _ ->
            ok("{\"items\":[{\"snippet\":{},\"status\":{\"lifeCycleStatus\":\"complete\"}}]}")
        }
        val unusable = YouTubeChatApi.resolveLiveChatId(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertNull(unusable.value)
    }

    @Test
    fun paramsErrorsAreRecognizedAndNeverAuth() {
        val transport = FakeTransport(handler = { _, _ -> paramsError() })
        val error = (YouTubeChatApi.resolveLiveChatId(transport, "tok")
            as YouTubeChatApi.ApiOutcome.Error).error
        assertTrue(error.isParams())
        assertFalse("a param rejection must never trigger re-auth", error.isAuth())
        assertFalse(error.isQuota())
    }

    @Test
    fun providerStopsOnParameterErrorsWithoutRelink() {
        val transport = FakeTransport(handler = { _, url ->
            when {
                url.contains("channels?") -> ok("{\"items\":[{\"snippet\":{\"title\":\"Gamer\"}}]}")
                url.contains("liveBroadcasts") -> paramsError()
                else -> HttpTransport.Result(404, "{}")
            }
        })
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        val host = FakeHost()
        try {
            provider.start(host)
            val connecting = host.events.poll(5, TimeUnit.SECONDS)
                ?: throw AssertionError("worker never posted CONNECTING")
            assertEquals(ChatConnectionState.CONNECTING, connecting.first)
            val error = host.events.poll(5, TimeUnit.SECONDS)
                ?: throw AssertionError("no terminal params-error post")
            assertEquals(ChatConnectionState.ERROR, error.first)
            val reason = error.second ?: ""
            assertTrue("must name the request-shape problem, got: $reason", reason.contains("parameter error"))
            assertFalse("must not ask for a re-link", reason.contains("relink", ignoreCase = true))
        } finally {
            provider.stop()
        }
    }

    @Test
    fun failedGrantPostsReasonAndAllowsRetry() {
        val provider = YouTubeChatProvider(FakeTransport(), FakeSupplier())
        try {
            provider.onInteractiveFailed("Google sign-in failed — tap LINK to retry.")
            val failed = provider.authState as ChatDeviceAuth.State.Failed
            assertTrue(failed.reason.contains("tap LINK"))
            // A fresh attempt re-arms from Failed (no stuck state).
            provider.beginLink()
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun identityFetchReadsOwnChannelTitle() {
        val transport = FakeTransport(handler = { _, url ->
            assertTrue("identity must use the mine filter", url.contains("channels?") && url.contains("mine=true"))
            ok("{\"items\":[{\"snippet\":{\"title\":\"Gamer One\"}}]}")
        })
        val title = YouTubeChatApi.fetchOwnChannelTitle(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertEquals("Gamer One", title.value)
        transport.handler = { _, _ -> ok("{\"items\":[]}") }
        val none = YouTubeChatApi.fetchOwnChannelTitle(transport, "tok") as YouTubeChatApi.ApiOutcome.Ok
        assertNull(none.value)
        transport.handler = { _, _ -> null }
        assertTrue(
            YouTubeChatApi.fetchOwnChannelTitle(transport, "tok")
                is YouTubeChatApi.ApiOutcome.TransportFailed
        )
    }

    @Test
    fun workerPostsChannelTitleNote() {
        val transport = FakeTransport(handler = { _, url ->
            when {
                url.contains("channels?") -> ok("{\"items\":[{\"snippet\":{\"title\":\"Gamer One\"}}]}")
                url.contains("liveBroadcasts") ->
                    ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                // Exact documented route; a legacy-route URL must never
                // be answered (it would hide a route regression).
                url.startsWith("https://www.googleapis.com/youtube/v3/liveChat/messages?") ->
                    ok("{\"pollingIntervalMillis\":60000,\"items\":[]}")
                url.contains("/liveChat/messages") ->
                    ok("{\"pollingIntervalMillis\":60000,\"items\":[]}")
                else -> HttpTransport.Result(404, "{}")
            }
        })
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        val host = FakeHost()
        try {
            provider.start(host)
            // Request-ledger telemetry is emitted before the identity response;
            // wait for the specific note rather than asserting queue order.
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            var channelTitle: Triple<ChatProviderId, String, String>? = null
            while (channelTitle == null) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) break
                val note = host.notes.poll(remaining, TimeUnit.NANOSECONDS) ?: break
                if (note.second == "channel_title") channelTitle = note
            }
            val note = channelTitle ?: throw AssertionError("no channel_title note posted")
            assertEquals(ChatProviderId.YOUTUBE, note.first)
            assertEquals("channel_title", note.second)
            assertEquals("Gamer One", note.third)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun aNonJsonBodyIsAGatewayErrorNotAChat404() {
        // An empty or HTML body is NOT a YouTube API 404: it never came
        // through the API's JSON error channel. It must classify as a
        // gateway error — retryable, honest line, no raw HTML/empty-body
        // diagnostic, never read as chat not-found. With no transport
        // evidence the origin stays UNCONFIRMED (no VPN assertion).
        for (body in listOf("", "<!DOCTYPE html><html>404</html>", "Not Found")) {
            val error = YouTubeChatApi.parseApiError(body, 404)
            assertEquals(404, error.code)
            assertEquals("non_json_gateway", error.reason)
            assertTrue("must include the HTTP code, got: ${error.message}", error.message.contains("404"))
            assertTrue(
                "must state the invalid response, got: ${error.message}",
                error.message.contains("invalid response")
            )
            assertTrue("origin must stay unconfirmed, got: ${error.message}", error.message.contains("not confirmed"))
            assertTrue("must not assert a VPN without evidence, got: ${error.message}", !error.message.contains("is intercepting"))
            assertTrue("never not-found", !error.isNotFound())
            assertTrue("always gateway", error.isGateway())
            assertEquals(
                ChatRecoveryPolicy.Action.BACKOFF,
                ChatRecoveryPolicy.forMessagesError(error, 0)
            )
        }
        // Evidence-based branches:
        // 1. Redirect off Google's API host -> intermediary is named.
        val redirected = YouTubeChatApi.parseApiError(
            "<!DOCTYPE html>", 302, "", YouTubeChatApi.TransportMeta(
                contentType = "text/html", locationHeader = "https://portal.example.net/login?next=x"
            )
        )
        assertTrue("redirect must name the intermediary host, got: ${redirected.message}", redirected.message.contains("portal.example.net"))
        assertTrue(redirected.message.contains("likely intercepting"))
        // 2. Google's own edge answered a 404 -> route/resource verdict, no VPN claim.
        val googleEdge = YouTubeChatApi.parseApiError(
            "<!DOCTYPE html>", 404, "", YouTubeChatApi.TransportMeta(serverHeader = "gws")
        )
        assertTrue("must name the route verdict, got: ${googleEdge.message}", googleEdge.message.contains("route or resource was not served"))
        assertTrue(!googleEdge.message.contains("likely intercepting"))
        // 3. Non-Google server header -> possible intermediary (conditional).
        val foreign = YouTubeChatApi.parseApiError(
            "<html>blocked</html>", 403, "", YouTubeChatApi.TransportMeta(serverHeader = "Fortigate")
        )
        assertTrue(foreign.message.contains("may be intercepting"))
    }

    @Test
    fun streamLiveChatNotFoundIsReResolvedBoundedThenTerminal() {
        val transport = FakeTransport(handler = { _, url ->
            when {
                url.contains("channels?") -> ok("{\"items\":[{\"snippet\":{\"title\":\"Gamer One\"}}]}")
                url.contains("liveBroadcasts") ->
                    ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                else -> HttpTransport.Result(404, "{}")
            }
        })
        val stream = RepeatedChatNotFoundStream()
        val provider = YouTubeChatProvider(transport, FakeSupplier(), stream = stream)
        val host = FakeHost()
        try {
            provider.start(host)
            var sawError = false
            var sawReResolve = false
            var errorReason = ""
            // Bounded re-resolution: 2s + 4s + 8s of backoff plus margin.
            val deadline = System.currentTimeMillis() + 30_000L
            while (System.currentTimeMillis() < deadline) {
                val event = host.events.poll(200, TimeUnit.MILLISECONDS) ?: continue
                if (event.first == ChatConnectionState.RECONNECTING &&
                    event.second?.contains("Re-checking") == true
                ) {
                    sawReResolve = true
                }
                if (event.first == ChatConnectionState.ERROR) {
                    sawError = true
                    errorReason = event.second ?: ""
                    break
                }
            }
            assertTrue("a not-found chat must be re-resolved before giving up", sawReResolve)
            assertTrue("after bounded re-resolution the chat must end in ERROR, got: $errorReason", sawError)
            assertTrue("must explain chat not found, got: $errorReason", errorReason.contains("not found", ignoreCase = true))
            assertFalse("must not ask for relink, got: $errorReason", errorReason.contains("relink", ignoreCase = true))
            assertEquals("initial attempt plus three bounded re-resolutions", 4, stream.starts.get())
            assertEquals("initial resolution plus three re-resolutions", 4,
                transport.calls.count { it.contains("liveBroadcasts") })
            // Give it a moment; it must not post RECONNECTING after terminal ERROR.
            val after = host.events.poll(800, TimeUnit.MILLISECONDS)
            if (after != null) {
                assertFalse(
                    "must not infinite-reconnect after permanent 404, got: ${after.first} ${after.second}",
                    after.first == ChatConnectionState.RECONNECTING
                )
            }
        } finally {
            provider.stop()
        }
    }

    @Test
    fun pollGateway404KeepsRetryingWithAnHonestLine() {
        // Reversed on device feedback: a non-JSON 404 ("Not Found" HTML or
        // text from a proxy) must NOT terminate the chat session — the old
        // behaviour was the reported bug (ERROR with a raw diagnostic while
        // the real cause was the network path). It retries with backoff and
        // posts the honest gateway line instead of killing the session.
        val transport = FakeTransport(handler = { _, url ->
            when {
                url.contains("channels?") -> ok("{\"items\":[{\"snippet\":{\"title\":\"Gamer One\"}}]}")
                url.contains("liveBroadcasts") ->
                    ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                url.startsWith("https://www.googleapis.com/youtube/v3/liveChat/messages?") ->
                    HttpTransport.Result(404, "<!DOCTYPE html>Not Found")
                // The legacy unrouted path must never be called again.
                url.contains("/youtube/v3/liveChatMessages") ->
                    HttpTransport.Result(599, "legacy route must not be used")
                else -> HttpTransport.Result(404, "{}")
            }
        })
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        val host = FakeHost()
        try {
            provider.start(host)
            var sawReconnecting = false
            var reconnectLine = ""
            var sawError = false
            var errorLine = ""
            // ~6 s of events (poll + first backoff) is plenty to see the
            // honest RECONNECTING line and the absence of a terminal ERROR.
            val deadline = System.currentTimeMillis() + 6_000L
            while (System.currentTimeMillis() < deadline) {
                val event = host.events.poll(200, TimeUnit.MILLISECONDS) ?: continue
                when (event.first) {
                    ChatConnectionState.RECONNECTING ->
                        if (event.second?.contains("invalid response") == true) {
                            sawReconnecting = true
                            reconnectLine = event.second ?: ""
                        }
                    ChatConnectionState.ERROR -> {
                        sawError = true
                        errorLine = event.second ?: ""
                    }
                    else -> Unit
                }
            }
            assertFalse(
                "an intercepted 404 must NOT terminate the session, got: $errorLine",
                sawError
            )
            assertTrue(
                "must post the honest gateway line, got: $reconnectLine",
                sawReconnecting && reconnectLine.contains("invalid response")
            )
        } finally {
            provider.stop()
        }
    }
}
