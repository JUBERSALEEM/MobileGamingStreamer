package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L2 YouTube API surface: request/response contracts against a fake
 * transport — liveChatId resolve, page parsing (with non-text events
 * skipped), send, and error taxonomy. Auth is Play-services-side
 * ([YouTubeAuthFlowTest] covers the provider flow). No network, no
 * sleeps, fully deterministic.
 */
class YouTubeChatApiTest {

    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null },
        var nowMs: Long = 1_700_000_000_000L
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        override fun wallMs(): Long = nowMs
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls.add("GET $url")
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            calls.add("POST $url $fields")
            return handler("POST", url)
        }

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            calls.add("POST $url $body")
            return handler("POST", url)
        }
    }

    private class FakeSupplier : YouTubeTokenSupplier {
        override fun authorizeSilently(): SilentAuth = SilentAuth.NeedsInteraction
        override fun dropCached(accessToken: String) {}
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    private fun json(text: String): JsonLite.Value? = JsonLite.parse(text)

    @Test
    fun quotaCostsMatchDocs() {
        // Pinned against Google's current Quota Calculator table
        // (checked 2026-12-15): chat list/streamList=5, insert=20,
        // broadcasts.list=1. An older cached v3 search result said list=1;
        // the current canonical table is the source of truth here.
        assertEquals(5, YouTubeChatApi.COST_CHAT_LIST)
        assertEquals(20, YouTubeChatApi.COST_CHAT_INSERT)
        assertEquals(1, YouTubeChatApi.COST_BROADCAST_LIST)
    }

    @Test
    fun resolveLiveChatIdOutcomes() {
        val transport = FakeTransport(handler = { _, _ ->
            ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"}}]}")
        })
        val found = YouTubeChatApi.resolveLiveChatId(transport, "a")
            as YouTubeChatApi.ApiOutcome.Ok
        assertEquals("chat9", found.value)
        transport.handler = { _, _ -> ok("{\"items\":[]}") }
        val none = YouTubeChatApi.resolveLiveChatId(transport, "a")
            as YouTubeChatApi.ApiOutcome.Ok
        assertNull(none.value)
        transport.handler = { _, _ -> null }
        assertTrue(
            YouTubeChatApi.resolveLiveChatId(transport, "a")
                is YouTubeChatApi.ApiOutcome.TransportFailed
        )
        transport.handler = { _, _ ->
            HttpTransport.Result(
                403,
                "{\"error\":{\"code\":403,\"message\":\"q\",\"errors\":[{\"reason\":\"quotaExceeded\"}]}}"
            )
        }
        val error = YouTubeChatApi.resolveLiveChatId(transport, "a")
            as YouTubeChatApi.ApiOutcome.Error
        assertTrue(error.error.isQuota())
    }

    @Test
    fun listParsesTextAndSkipsNonText() {
        val transport = FakeTransport(handler = { _, url ->
            assertTrue(url.contains("liveChatId=chat9"))
            ok(
                "{\"nextPageToken\":\"tok2\",\"pollingIntervalMillis\":8000," +
                    "\"pageInfo\":{\"resultsPerPage\":3}," +
                    "\"items\":[" +
                    "{\"id\":\"m1\",\"snippet\":{\"type\":\"textMessageEvent\"," +
                    "\"textMessageDetails\":{\"messageText\":\"Hello\"}}," +
                    "\"authorDetails\":{\"displayName\":\"Ann\",\"isChatModerator\":true}}," +
                    "{\"id\":\"m2\",\"snippet\":{\"type\":\"pollEvent\"}," +
                    "\"authorDetails\":{\"displayName\":\"Sys\"}}," +
                    "{\"id\":\"m3\",\"snippet\":{\"type\":\"superChatEvent\"," +
                    "\"superChatDetails\":{\"userComment\":\"\",\"amountDisplayString\":\"\$5\"}}," +
                    "\"authorDetails\":{\"displayName\":\"Bo\",\"isChatSponsor\":true}}" +
                    "]}"
            )
        })
        val page = (YouTubeChatApi.listMessages(transport, "a", "chat9", null, 123L)
            as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals("tok2", page.nextPageToken)
        assertEquals(8_000L, page.pollDelayMs)
        assertEquals(false, page.offline)
        assertEquals(listOf("m1", "m3"), page.messages.map { it.id })
        assertEquals("Hello", page.messages[0].text)
        assertEquals("Ann", page.messages[0].author)
        assertTrue(page.messages[0].moderator)
        assertEquals("Super Chat \$5", page.messages[1].text)
        assertTrue(page.messages[1].sponsor)
        assertEquals(ChatProviderId.YOUTUBE, page.messages[0].provider)
        assertEquals(123L, page.messages[0].wallMs)
    }

    @Test
    fun listFloorsPollIntervalAndFlagsOffline() {
        val transport = FakeTransport(handler = { _, _ ->
            ok("{\"pollingIntervalMillis\":500,\"offlineAt\":\"2026-01-01T00:00:00Z\",\"items\":[]}")
        })
        val page = (YouTubeChatApi.listMessages(transport, "a", "c", "tok", 1L)
            as YouTubeChatApi.ApiOutcome.Ok).value
        assertEquals(YouTubeChatApi.MIN_POLL_MS, page.pollDelayMs)
        assertTrue(page.offline)
        assertTrue(transport.calls.first().contains("pageToken=tok"))
    }

    @Test
    fun insertSendsAndValidates() {
        val transport = FakeTransport(handler = { _, _ -> ok("{\"id\":\"sent1\"}") })
        val sent = YouTubeChatApi.insertMessage(transport, "a", "chat9", "Hi!")
            as YouTubeChatApi.ApiOutcome.Ok
        assertEquals("sent1", sent.value)
        assertTrue(transport.calls.first().contains("Hi!"))
        val empty = YouTubeChatApi.insertMessage(transport, "a", "chat9", "   ")
            as YouTubeChatApi.ApiOutcome.Error
        assertEquals("empty_message", empty.error.reason)
    }

    @Test
    fun errorTaxonomy() {
        assertTrue(YouTubeChatApi.ApiError(403, "quotaExceeded", "").isQuota())
        assertTrue(YouTubeChatApi.ApiError(403, "dailyLimitExceeded", "").isQuota())
        assertTrue(YouTubeChatApi.ApiError(401, "authError", "").isAuth())
        assertTrue(YouTubeChatApi.ApiError(401, "whatever", "").isAuth())
        assertTrue(!YouTubeChatApi.ApiError(403, "quotaExceeded", "").isAuth())
        val parsed = YouTubeChatApi.parseApiError(
            "{\"error\":{\"code\":404,\"message\":\"gone\"," +
                "\"errors\":[{\"reason\":\"notFound\"}]}}",
            404
        )
        assertEquals("notFound", parsed.reason)
        assertEquals("gone", parsed.message)
    }

    @Test
    fun jsonEscapeCoversWireChars() {
        assertEquals("a\\\"b\\\\c", YouTubeChatApi.jsonEscape("a\"b\\c"))
        assertEquals("x\\ny", YouTubeChatApi.jsonEscape("x\ny"))
        // A control char escapes; normal unicode passes through.
        assertEquals("\\u0001é", YouTubeChatApi.jsonEscape("\u0001é"))
    }

    @Test
    fun tokenBundleRoundTripsAndRejectsGarbage() {
        val tokens = ChatDeviceAuth.Tokens("acc+tok/en", "ref|tok", 999L)
        val decoded = ChatTokenBundle.decode(ChatTokenBundle.encode(tokens))
        assertEquals(tokens, decoded)
        assertEquals(null, ChatTokenBundle.decode(null))
        assertEquals(null, ChatTokenBundle.decode("v9|a|b|1"))
        assertEquals(null, ChatTokenBundle.decode("v1|only-two"))
        assertEquals(null, ChatTokenBundle.decode(ChatTokenBundle.encode(tokens) + "|extra"))
    }

    @Test
    fun providerLinkAndStopSmoke() {
        val transport = FakeTransport(handler = { _, _ -> ok("{}") })
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        // beginLink arms (stays Idle: the activity completes it).
        provider.beginLink()
        assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        provider.onInteractiveGrant("tok1")
        val granted = provider.authState as ChatDeviceAuth.State.Authorized
        assertEquals("tok1", granted.tokens.accessToken)
        assertNull(granted.tokens.refreshToken)
        provider.onInteractiveDenied("  ")
        assertTrue(provider.authState is ChatDeviceAuth.State.Denied)
        provider.onInteractiveFailed("boom")
        val failed = provider.authState as ChatDeviceAuth.State.Failed
        assertEquals("boom", failed.reason)
        provider.unlink()
        assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        // Start/stop smoke: CONNECTING posts synchronously, stop always
        // lands DISCONNECTED (bounded join via interrupt).
        val states = mutableListOf<ChatConnectionState>()
        val host = object : ChatSessionHost {
            override fun wallMs(): Long = 1L
            override fun elapsedMs(): Long = 1L
            override fun postMessage(message: ChatMessage) {}
            override fun postState(
                provider: ChatProviderId,
                state: ChatConnectionState,
                reason: String?
            ) {
                states.add(state)
            }

            override fun postSend(send: ChatSend) {}
            override fun postNote(provider: ChatProviderId, key: String, value: String) {}
        }
        provider.start(host)
        provider.stop()
        assertTrue(states.first() == ChatConnectionState.CONNECTING)
        assertTrue(states.last() == ChatConnectionState.DISCONNECTED)
        val id = provider.queueSend("  ")
        provider.retrySend(id)
        provider.retrySend("nope")
    }

    @Test
    fun strictPickAttachesOnlyLiveStageBroadcasts() {
        // live stage wins.
        assertEquals(
            "chatLive",
            YouTubeChatApi.pickLiveChatIdStrict(
                json(
                    """
                    {"items":[
                      {"snippet":{"liveChatId":"chatDone"},"status":{"lifeCycleStatus":"complete"}},
                      {"snippet":{"liveChatId":"chatLive"},"status":{"lifeCycleStatus":"live"}}
                    ]}
                    """.trimIndent()
                )
            )
        )
        // liveStarting also qualifies.
        assertEquals(
            "chatStart",
            YouTubeChatApi.pickLiveChatIdStrict(
                json(
                    """
                    {"items":[
                      {"snippet":{"liveChatId":"chatStart"},"status":{"lifeCycleStatus":"liveStarting"}}
                    ]}
                    """.trimIndent()
                )
            )
        )
        // A completed broadcast with a liveChatId is IGNORED by the
        // strict pick — an idle dashboard must never attach to and poll
        // an archived chat (pure quota burn at the server floor).
        assertNull(
            YouTubeChatApi.pickLiveChatIdStrict(
                json(
                    """
                    {"items":[
                      {"snippet":{"liveChatId":"chatDone"},"status":{"lifeCycleStatus":"complete"}}
                    ]}
                    """.trimIndent()
                )
            )
        )
        // No items / garbage → null, never a guess.
        assertNull(YouTubeChatApi.pickLiveChatIdStrict(json("{}")))
        assertNull(YouTubeChatApi.pickLiveChatIdStrict(null))
        // Compatibility: the UNSTRICT pick still serves in-session
        // attach (documented fallback over completed broadcasts).
        assertEquals(
            "chatDone",
            YouTubeChatApi.pickLiveChatId(
                json(
                    """
                    {"items":[
                      {"snippet":{"liveChatId":"chatDone"},"status":{"lifeCycleStatus":"complete"}}
                    ]}
                    """.trimIndent()
                )
            )
        )
    }

    @Test
    fun chatFreshnessDefaultsTo20sAndTheFloorNeverUndercutsTheServer() {
        // Default 20 s; 30/60 selectable; 5 s ONLY as the explicit
        // compatibility option; anything unknown falls back to 20 s.
        assertEquals(20_000L, YouTubeChatApi.decodeFreshnessMs(null))
        assertEquals(20_000L, YouTubeChatApi.decodeFreshnessMs("garbage"))
        assertEquals(30_000L, YouTubeChatApi.decodeFreshnessMs("30"))
        assertEquals(60_000L, YouTubeChatApi.decodeFreshnessMs("60"))
        assertEquals(5_000L, YouTubeChatApi.decodeFreshnessMs("5"))
        assertEquals("20", YouTubeChatApi.encodeFreshnessMs(20_000L))
        // The effective wait is max(server interval, user freshness):
        // a slow server request is honored, a fast one is floored.
        assertEquals(45_000L, YouTubeChatApi.effectivePollDelayMs(45_000L, 20_000L))
        assertEquals(30_000L, YouTubeChatApi.effectivePollDelayMs(10_000L, 30_000L))
        assertEquals(60_000L, YouTubeChatApi.effectivePollDelayMs(5_000L, 60_000L))
        assertEquals(20_000L, YouTubeChatApi.effectivePollDelayMs(5_000L, 20_000L))
        // The 5 s compatibility option still never undercuts the server.
        assertEquals(8_000L, YouTubeChatApi.effectivePollDelayMs(8_000L, 5_000L))
        // And it never goes below the protocol floor.
        assertEquals(5_000L, YouTubeChatApi.effectivePollDelayMs(5_000L, 5_000L))
    }
}
