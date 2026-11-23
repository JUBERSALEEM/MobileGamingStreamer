package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L2 YouTube API surface: request/response contracts against a fake
 * transport — device flow, token refresh, liveChatId resolve, page
 * parsing (with non-text events skipped), send, and error taxonomy.
 * No network, no sleeps, fully deterministic.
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

    private fun ok(body: String) = HttpTransport.Result(200, body)

    @Test
    fun deviceCodeIssueParses() {
        val transport = FakeTransport(handler = { _, _ ->
            ok(
                "{\"device_code\":\"d1\",\"user_code\":\"ABCD-EFGH\"," +
                    "\"verification_url\":\"https://google.com/device\"," +
                    "\"expires_in\":1800,\"interval\":5}"
            )
        })
        val code = YouTubeChatApi.requestDeviceCode(transport, "client")!!
        assertEquals("d1", code.deviceCode)
        assertEquals("ABCD-EFGH", code.userCode)
        assertEquals("https://google.com/device", code.verificationUri)
        assertEquals(transport.nowMs + 1_800_000L, code.expiresAtMs)
        assertEquals(5_000L, code.pollIntervalMs)
        assertNull(YouTubeChatApi.requestDeviceCode(transport, "  "))
    }

    @Test
    fun deviceCodeIssueRejectsBadResponses() {
        val transport = FakeTransport(handler = { _, _ -> HttpTransport.Result(400, "{}") })
        assertNull(YouTubeChatApi.requestDeviceCode(transport, "client"))
        transport.handler = { _, _ -> null }
        assertNull(YouTubeChatApi.requestDeviceCode(transport, "client"))
        transport.handler = { _, _ -> ok("{\"device_code\":\"only\"}") }
        assertNull(YouTubeChatApi.requestDeviceCode(transport, "client"))
    }

    @Test
    fun devicePollOutcomes() {
        val transport = FakeTransport()
        transport.handler = { _, _ ->
            ok("{\"access_token\":\"a1\",\"expires_in\":3600,\"refresh_token\":\"r1\"}")
        }
        val granted = YouTubeChatApi.pollDeviceGrant(transport, "c", "d")
            as YouTubeChatApi.DevicePoll.Granted
        assertEquals("a1", granted.tokens.accessToken)
        assertEquals("r1", granted.tokens.refreshToken)
        assertEquals(transport.nowMs + 3_600_000L, granted.tokens.accessExpiresAtMs)
        transport.handler = { _, _ -> HttpTransport.Result(400, "{\"error\":\"authorization_pending\"}") }
        assertTrue(
            YouTubeChatApi.pollDeviceGrant(transport, "c", "d") is YouTubeChatApi.DevicePoll.Pending
        )
        transport.handler = { _, _ -> HttpTransport.Result(400, "{\"error\":\"slow_down\"}") }
        val slow = YouTubeChatApi.pollDeviceGrant(transport, "c", "d")
            as YouTubeChatApi.DevicePoll.SlowDown
        assertTrue(slow.extraDelayMs > 0)
        transport.handler = { _, _ -> HttpTransport.Result(400, "{\"error\":\"access_denied\"}") }
        assertTrue(
            YouTubeChatApi.pollDeviceGrant(transport, "c", "d") is YouTubeChatApi.DevicePoll.Denied
        )
        transport.handler = { _, _ -> HttpTransport.Result(400, "{\"error\":\"expired_token\"}") }
        assertTrue(
            YouTubeChatApi.pollDeviceGrant(transport, "c", "d") is YouTubeChatApi.DevicePoll.Lapsed
        )
        transport.handler = { _, _ -> null }
        assertTrue(
            YouTubeChatApi.pollDeviceGrant(transport, "c", "d") is YouTubeChatApi.DevicePoll.Failed
        )
    }

    @Test
    fun refreshKeepsOldTokenWhenNotRotated() {
        val transport = FakeTransport(handler = { _, _ ->
            ok("{\"access_token\":\"a2\",\"expires_in\":100}")
        })
        val kept = YouTubeChatApi.refreshAccessToken(transport, "c", "old")!!
        assertEquals("a2", kept.accessToken)
        assertEquals("old", kept.refreshToken)
        transport.handler = { _, _ ->
            ok("{\"access_token\":\"a3\",\"refresh_token\":\"new\",\"expires_in\":100}")
        }
        assertEquals("new", YouTubeChatApi.refreshAccessToken(transport, "c", "old")!!.refreshToken)
        transport.handler = { _, _ -> HttpTransport.Result(400, "{}") }
        assertNull(YouTubeChatApi.refreshAccessToken(transport, "c", "old"))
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
        val transport = FakeTransport(handler = { _, _ ->
            ok(
                "{\"device_code\":\"d1\",\"user_code\":\"U1\"," +
                    "\"verification_url\":\"https://v\",\"expires_in\":99,\"interval\":1}"
            )
        })
        val store = object : ChatTokenStore {
            val map = mutableMapOf<String, String>()
            override fun load(slot: String): String? = map[slot]
            override fun save(slot: String, raw: String) {
                map[slot] = raw
            }

            override fun clear(slot: String) {
                map.remove(slot)
            }
        }
        val provider = YouTubeChatProvider(transport, store, { "client" })
        provider.beginLink()
        val issued = provider.authState as ChatDeviceAuth.State.CodeIssued
        assertEquals("U1", issued.code.userCode)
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
}
