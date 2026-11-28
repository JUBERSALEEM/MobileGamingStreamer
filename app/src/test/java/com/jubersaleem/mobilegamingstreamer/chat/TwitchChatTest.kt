package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L3: Twitch HTTP surface + live provider loop over loopback fakes. */
class TwitchChatTest {
    private class FakeTransport(
        val handler: (method: String, url: String) -> HttpTransport.Result?
    ) : HttpTransport {
        val calls = mutableListOf<String>()

        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls += "GET $url"
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            calls += "POST $url ${fields["grant_type"] ?: fields.keys.first()}"
            return handler("POST", url)
        }

        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? {
            calls += "POST $url"
            return handler("POST", url)
        }

        override fun wallMs(): Long = 1_000L
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    @Test
    fun pendingDeviceCodeResponseCannotRestoreUnlinkedState() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val transport = FakeTransport { _, _ ->
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            ok("{\"device_code\":\"d1\",\"user_code\":\"U1\",\"verification_uri\":\"https://id.twitch.tv/activate\",\"expires_in\":300,\"interval\":5}")
        }
        val provider = TwitchChatProvider(transport, LoopFactory(LoopSocket(emptyList())), authStore(), { "client" })
        // Do not start the worker: this isolates the in-flight code request boundary.
        val linking = Thread { provider.beginLink() }
        try {
            linking.start()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            provider.unlink()
            release.countDown()
            linking.join(5_000L)
            assertTrue(!linking.isAlive)
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        } finally {
            release.countDown()
            linking.join(5_000L)
            provider.stop()
        }
    }

    @Test
    fun deviceIssueAndGrantRoundTrip() {
        val transport = FakeTransport { _, _ ->
            ok(
                "{\"device_code\":\"d1\",\"user_code\":\"U1\"," +
                    "\"verification_uri\":\"https://id.twitch.tv/activate\"," +
                    "\"expires_in\":300,\"interval\":5}"
            )
        }
        val code = TwitchChatApi.requestDeviceCode(transport, "client")!!
        assertEquals("U1", code.userCode)
        assertEquals(1_000L + 300_000L, code.expiresAtMs)

        val grant = FakeTransport { _, _ ->
            ok("{\"access_token\":\"a1\",\"refresh_token\":\"r1\",\"expires_in\":100}")
        }
        when (val poll = TwitchChatApi.pollDeviceGrant(grant, "client", "d1")) {
            is TwitchChatApi.DevicePoll.Granted -> {
                assertEquals("a1", poll.tokens.accessToken)
                assertEquals("r1", poll.tokens.refreshToken)
            }
            else -> throw AssertionError("expected grant, got $poll")
        }
        val denied = FakeTransport { _, _ ->
            HttpTransport.Result(400, "{\"message\":\"authorization denied by user\"}")
        }
        assertTrue(TwitchChatApi.pollDeviceGrant(denied, "c", "d") is TwitchChatApi.DevicePoll.Denied)
        val pending = FakeTransport { _, _ ->
            HttpTransport.Result(400, "{\"message\":\"authorization pending\"}")
        }
        assertTrue(TwitchChatApi.pollDeviceGrant(pending, "c", "d") is TwitchChatApi.DevicePoll.Pending)
    }

    @Test
    fun validateAndViewers() {
        val transport = FakeTransport { _, url ->
            when {
                url.contains("validate") -> ok("{\"login\":\"Streamer\",\"user_id\":\"9\"}")
                url.contains("streams") -> ok("{\"data\":[{\"viewer_count\":42}]}")
                else -> HttpTransport.Result(404, "{}")
            }
        }
        val identity = TwitchChatApi.validateToken(transport, "a")!!
        assertEquals("streamer", identity.login)
        assertEquals("9", identity.userId)
        assertEquals(42L, TwitchChatApi.viewerCount(transport, "c", "a", "streamer"))

        val offline = FakeTransport { _, _ -> ok("{\"data\":[]}") }
        assertNull(TwitchChatApi.viewerCount(offline, "c", "a", "s"))
        val bad = FakeTransport { _, _ -> HttpTransport.Result(401, "{}") }
        assertNull(TwitchChatApi.validateToken(bad, "a"))
    }

    @Test
    fun refreshKeepsRotationOptional() {
        val transport = FakeTransport { _, _ ->
            ok("{\"access_token\":\"a2\",\"expires_in\":100}")
        }
        val kept = TwitchChatApi.refreshAccessToken(transport, "c", "old")!!
        assertEquals("a2", kept.accessToken)
        assertEquals("old", kept.refreshToken)
    }

    /** Loopback socket: scripted lines in, sent lines out. */
    private class LoopSocket(lines: List<String>) : TwitchSocket {
        private val inbound = java.util.ArrayDeque(lines)
        val sent = mutableListOf<String>()

        @Volatile
        var open = true

        override fun sendLine(line: String): Boolean {
            if (!open) return false
            sent += line
            return true
        }

        override fun readLine(timeoutMs: Int): String? {
            if (!open) throw java.io.IOException("closed")
            return inbound.pollFirst() // null = quiet tick
        }

        override fun close() {
            open = false
        }
    }

    private class LoopFactory(val socket: LoopSocket) : TwitchSocketFactory {
        var connects = 0

        override fun connect(host: String, port: Int, timeoutMs: Int): TwitchSocket? {
            connects++
            return socket
        }
    }

    private class FakeHost : ChatSessionHost {
        val states = LinkedBlockingQueue<ChatConnectionState>()
        val messages = LinkedBlockingQueue<ChatMessage>()
        val sends = LinkedBlockingQueue<ChatSend>()
        val notes = LinkedBlockingQueue<Pair<String, String>>()

        override fun postMessage(message: ChatMessage) {
            messages += message
        }

        override fun postSend(send: ChatSend) {
            sends += send
        }

        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {
            states += state
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {
            notes += key to value
        }

        override fun elapsedMs(): Long = System.currentTimeMillis()

        override fun wallMs(): Long = System.currentTimeMillis()
    }

    private class MemStore : ChatTokenStore {
        val map = mutableMapOf<String, String>()

        override fun load(slot: String): String? = map[slot]

        override fun save(slot: String, raw: String) {
            map[slot] = raw
        }

        override fun clear(slot: String) {
            map.remove(slot)
        }
    }

    private fun authStore(): MemStore {
        val store = MemStore()
        store.map[TwitchChatProvider.TOKEN_SLOT] = ChatTokenBundle.encode(
            ChatDeviceAuth.Tokens(
                "a1", "r1",
                System.currentTimeMillis() + 3_600_000L
            )
        )!!
        return store
    }

    @Test
    fun providerJoinsPostsAndSends() {
        val script = listOf(
            ":tmi.twitch.tv 001 streamer :Welcome",
            ":streamer!s@s JOIN #streamer",
            "@display-name=Bo :bo!b@b PRIVMSG #streamer :hello there"
        )
        val socket = LoopSocket(script)
        val transport = FakeTransport { method, url ->
            when {
                url.contains("validate") -> ok("{\"login\":\"streamer\",\"user_id\":\"9\"}")
                url.contains("streams") -> ok("{\"data\":[{\"viewer_count\":7}]}")
                else -> HttpTransport.Result(404, "{}")
            }
        }
        val host = FakeHost()
        val provider = TwitchChatProvider(
            transport, LoopFactory(socket), authStore(), { "client" },
            idleTimeoutMs = 60_000L
        )
        provider.start(host)
        try {
            val live = generateSequence { host.states.poll(5, TimeUnit.SECONDS) }
                .first { it == ChatConnectionState.LIVE || it == ChatConnectionState.ERROR }
            assertEquals(ChatConnectionState.LIVE, live)
            val msg = host.messages.poll(5, TimeUnit.SECONDS)!!
            assertEquals("hello there", msg.text)
            assertEquals("Bo", msg.author)
            assertEquals(Pair("viewer_count", "7"), host.notes.poll(5, TimeUnit.SECONDS))

            provider.queueSend("yo")
            val sent = generateSequence { host.sends.poll(5, TimeUnit.SECONDS) }
                .first { it.state == ChatSendState.SENT }
            assertEquals("yo", sent.text)
            assertTrue(socket.sent.any { it == "PRIVMSG #streamer :yo" })
        } finally {
            provider.stop()
        }
        // Login handshake went out first, in order.
        assertTrue(socket.sent.size >= 5)
        assertEquals("CAP REQ :twitch.tv/tags twitch.tv/commands", socket.sent[0])
        assertTrue(socket.sent[1].startsWith("PASS oauth:"))
        assertEquals("NICK streamer", socket.sent[2])
        assertEquals("JOIN #streamer", socket.sent[3])
    }

    @Test
    fun providerReconnectsOnReconnectAndPongs() {
        val socket = LoopSocket(
            listOf(
                ":tmi.twitch.tv 001 s :w",
                ":s!s@s JOIN #s",
                "PING :tmi",
                "RECONNECT"
            )
        )
        val transport = FakeTransport { _, url ->
            when {
                url.contains("validate") -> ok("{\"login\":\"s\",\"user_id\":\"1\"}")
                url.contains("streams") -> ok("{\"data\":[]}")
                else -> HttpTransport.Result(404, "{}")
            }
        }
        val factory = LoopFactory(socket)
        val host = FakeHost()
        val provider = TwitchChatProvider(
            transport, factory, authStore(), { "client" },
            idleTimeoutMs = 60_000L
        )
        provider.start(host)
        try {
            val live = generateSequence { host.states.poll(5, TimeUnit.SECONDS) }
                .first { it == ChatConnectionState.LIVE || it == ChatConnectionState.ERROR }
            assertEquals(ChatConnectionState.LIVE, live)
            // PONG answers the ping; RECONNECT loops back to a fresh connect.
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline) {
                if (factory.connects >= 2 && socket.sent.any { it == "PONG :tmi" }) break
                Thread.sleep(50L)
            }
            assertTrue(socket.sent.any { it == "PONG :tmi" })
            assertTrue(factory.connects >= 2)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun stopPostsDisconnectedAndFailsQueued() {
        val socket = LoopSocket(emptyList())
        val transport = FakeTransport { _, url ->
            when {
                url.contains("validate") -> ok("{\"login\":\"s\",\"user_id\":\"1\"}")
                else -> ok("{\"data\":[]}")
            }
        }
        val host = FakeHost()
        val provider = TwitchChatProvider(
            transport, LoopFactory(socket), authStore(), { "client" },
            idleTimeoutMs = 60_000L
        )
        provider.queueSend("stuck")
        provider.start(host)
        provider.stop()
        assertTrue(host.states.any { it == ChatConnectionState.DISCONNECTED })
        val failed = host.sends.poll(2, TimeUnit.SECONDS)!!
        assertEquals(ChatSendState.FAILED, failed.state)
    }

    @Test
    fun authFailureHaltsAsErrorAfterRefreshFails() {
        val socket = LoopSocket(
            listOf(
                ":tmi.twitch.tv 001 s :w",
                ":tmi.twitch.tv NOTICE * :Login authentication failed"
            )
        )
        val transport = FakeTransport { method, url ->
            when {
                url.contains("validate") -> ok("{\"login\":\"s\",\"user_id\":\"1\"}")
                url.contains("oauth2/token") -> HttpTransport.Result(400, "{\"message\":\"nope\"}")
                else -> ok("{\"data\":[]}")
            }
        }
        val host = FakeHost()
        val provider = TwitchChatProvider(
            transport, LoopFactory(socket), authStore(), { "client" },
            idleTimeoutMs = 60_000L
        )
        provider.start(host)
        try {
            val terminal = generateSequence { host.states.poll(5, TimeUnit.SECONDS) }
                .first { it == ChatConnectionState.LIVE || it == ChatConnectionState.ERROR }
            assertEquals(ChatConnectionState.ERROR, terminal)
        } finally {
            provider.stop()
        }
    }

    /**
     * L-H1: device-code issue (5s server interval) with a grant
     * that stays pending forever. Token polls are counted
     * atomically; the wall clock is real so the issued code never
     * reads as lapsed mid-test.
     */
    private class PendingTransport : HttpTransport {
        val tokenPolls = AtomicInteger(0)

        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? =
            HttpTransport.Result(404, "{}")

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            return when {
                url.contains("oauth2/device") -> HttpTransport.Result(
                    200,
                    "{\"device_code\":\"d9\",\"user_code\":\"U9\"," +
                        "\"verification_uri\":\"https://id.twitch.tv/activate\"," +
                        "\"expires_in\":300,\"interval\":5}"
                )
                url.contains("oauth2/token") -> {
                    tokenPolls.incrementAndGet()
                    HttpTransport.Result(400, "{\"message\":\"authorization pending\"}")
                }
                else -> HttpTransport.Result(404, "{}")
            }
        }

        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? =
            HttpTransport.Result(404, "{}")

        override fun wallMs(): Long = System.currentTimeMillis()
    }

    @Test
    fun pendingPollsRespectServerIntervalAfterLinkWake() {
        val transport = PendingTransport()
        val host = FakeHost()
        val provider = TwitchChatProvider(
            transport, LoopFactory(LoopSocket(emptyList())), MemStore(), { "client" },
            idleTimeoutMs = 60_000L
        )
        provider.start(host)
        try {
            // Worker reaches the idle park (ERROR precedes the 30s sleep).
            val idle = generateSequence { host.states.poll(5, TimeUnit.SECONDS) }
                .first { it == ChatConnectionState.ERROR }
            assertEquals(ChatConnectionState.ERROR, idle)
            // beginLink() issues the code on this thread, then
            // interrupts the parked worker to start polling.
            provider.beginLink()
            assertTrue(provider.authState is ChatDeviceAuth.State.CodeIssued)
            // Liveness: the first poll must land (worker is awake).
            val deadline = System.currentTimeMillis() + 5_000L
            while (transport.tokenPolls.get() < 1 && System.currentTimeMillis() < deadline) {
                Thread.sleep(50L)
            }
            assertEquals(1, transport.tokenPolls.get())
            // The server said 5s: 3s later exactly one poll exists.
            // (A sticky interrupt flag hot-spins here — thousands of
            // polls in the same window — so the margin is enormous,
            // and scheduling stalls can only delay poll #2 further.)
            Thread.sleep(3_000L)
            assertEquals(1, transport.tokenPolls.get())
        } finally {
            provider.stop()
        }
    }
}
