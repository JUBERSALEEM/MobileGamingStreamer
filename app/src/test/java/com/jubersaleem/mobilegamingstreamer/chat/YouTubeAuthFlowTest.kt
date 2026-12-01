package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * YouTube Play-services auth flow: cold-start silent grant, link
 * arming + interactive completion, hourly silent renewal, 401
 * recovery, halt guidance, and worker resurrection after a halt.
 */
class YouTubeAuthFlowTest {
    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        val authHeaders = mutableListOf<String?>()

        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls += "GET $url"
            authHeaders += headers["Authorization"]
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            calls += "POST $url"
            return handler("POST", url)
        }

        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? {
            calls += "POST $url"
            authHeaders += headers["Authorization"]
            return handler("POST", url)
        }

        override fun wallMs(): Long = System.currentTimeMillis()
    }

    private class FakeSupplier(
        var fallback: SilentAuth = SilentAuth.NeedsInteraction
    ) : YouTubeTokenSupplier {
        val script = ArrayDeque<SilentAuth>()
        val drops = mutableListOf<String>()
        var calls = 0

        override fun authorizeSilently(): SilentAuth {
            calls++
            return if (script.isNotEmpty()) script.removeFirst() else fallback
        }

        override fun dropCached(accessToken: String) {
            drops += accessToken
        }
    }

    private class FakeHost : ChatSessionHost {
        // One queue of (state, reason) pairs, in post order. A
        // polled state always carries its reason — separate state
        // and reason queues race (the waiter can observe the state
        // before the reason lands), which flakes reason assertions.
        // (Production ChatBus.postState keeps the pair together in
        // one snapshot entry, so this pairing matches reality.)
        val events = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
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
            events += state to reason
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {
            notes += key to value
        }

        override fun elapsedMs(): Long = System.currentTimeMillis()

        override fun wallMs(): Long = System.currentTimeMillis()
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    private fun liveHandler(): (String, String) -> HttpTransport.Result? = { _, url ->
        when {
            url.contains("liveBroadcasts") ->
                ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
            url.contains("liveChat") ->
                ok(
                    "{\"pollingIntervalMillis\":60000," +
                        "\"items\":[{\"id\":\"m1\",\"snippet\":{\"type\":\"textMessageEvent\"," +
                        "\"textMessageDetails\":{\"messageText\":\"hey\"}}," +
                        "\"authorDetails\":{\"displayName\":\"Ann\"}}]}"
                )
            else -> HttpTransport.Result(404, "{}")
        }
    }

    /**
     * Poll [FakeHost.events] until one of [want] arrives. Fails
     * fast on timeout (a bare poll-then-assert would hang the
     * harness forever when the worker never posts).
     */
    private fun awaitState(
        host: FakeHost,
        vararg want: ChatConnectionState
    ): Pair<ChatConnectionState, String?> {
        while (true) {
            val event = host.events.poll(5, TimeUnit.SECONDS)
                ?: throw AssertionError("timed out waiting for ${want.toList()}")
            if (event.first in want) return event
        }
    }

    private fun firstTerminal(host: FakeHost): ChatConnectionState {
        return awaitState(host, ChatConnectionState.LIVE, ChatConnectionState.ERROR).first
    }

    @Test
    fun oldInteractiveResultCannotOverwriteAnExplicitRelink() {
        val provider = YouTubeChatProvider(FakeTransport(), FakeSupplier())
        val ticket = provider.interactiveGeneration()
        provider.beginLink()
        provider.unlink()
        provider.beginLink()
        provider.onInteractiveGrant("old-account", ticket)
        assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        provider.onInteractiveGrant("new-account", provider.interactiveGeneration())
        assertEquals("new-account", (provider.authState as ChatDeviceAuth.State.Authorized).tokens.accessToken)
        provider.stop()
    }

    @Test
    fun blockedColdStartGrantCannotRestoreAccountAfterUnlink() {
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val remembered = java.util.concurrent.CopyOnWriteArrayList<String>()
        val supplier = object : YouTubeTokenSupplier {
            override fun authorizeSilently(): SilentAuth {
                entered.countDown()
                // Model an API call which does not honor Thread.interrupt().
                while (true) {
                    try { release.await(); break } catch (_: InterruptedException) { }
                }
                return SilentAuth.Granted("obsolete-token")
            }
            override fun dropCached(accessToken: String) = Unit
            override fun rememberToken(accessToken: String) { remembered += accessToken }
        }
        val provider = YouTubeChatProvider(FakeTransport(), supplier)
        try {
            provider.start(FakeHost())
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            provider.unlink()
            release.countDown()
            provider.stop() // joins the worker after it consumes the obsolete response
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
            assertTrue(remembered.isEmpty())
            provider.onInteractiveGrant("late-interactive-token")
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
            assertTrue(remembered.isEmpty())
        } finally {
            release.countDown()
            provider.stop()
        }
    }

    @Test
    fun coldStartSilentGrantGoesLive() {
        val transport = FakeTransport(liveHandler())
        val supplier = FakeSupplier(SilentAuth.Granted("tok1"))
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, supplier)
        provider.start(host)
        try {
            assertEquals(ChatConnectionState.LIVE, firstTerminal(host))
            val msg = host.messages.poll(5, TimeUnit.SECONDS)!!
            assertEquals("hey", msg.text)
            assertEquals("Ann", msg.author)
            assertTrue(transport.authHeaders.all { it == "Bearer tok1" })
            assertTrue(provider.authState is ChatDeviceAuth.State.Authorized)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun unlinkedStartParksThenGrantProceeds() {
        val transport = FakeTransport(liveHandler())
        val supplier = FakeSupplier(SilentAuth.NeedsInteraction)
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, supplier)
        provider.start(host)
        try {
            assertEquals(ChatConnectionState.ERROR, firstTerminal(host))
            provider.beginLink()
            // Armed: worker switches to the sign-in wait.
            assertEquals(
                ChatConnectionState.CONNECTING,
                awaitState(host, ChatConnectionState.CONNECTING).first
            )
            provider.onInteractiveGrant("tok2")
            assertEquals(ChatConnectionState.LIVE, firstTerminal(host))
            assertTrue(transport.authHeaders.all { it == "Bearer tok2" })
        } finally {
            provider.stop()
        }
    }

    @Test
    fun deniedGrantPostsReason() {
        val transport = FakeTransport(liveHandler())
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        provider.start(host)
        try {
            assertEquals(ChatConnectionState.ERROR, firstTerminal(host))
            provider.beginLink()
            provider.onInteractiveDenied("Sign-in was cancelled.")
            val denied = awaitState(host, ChatConnectionState.ERROR)
            assertEquals("Sign-in was cancelled.", denied.second)
            assertTrue(provider.authState is ChatDeviceAuth.State.Denied)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun expiredTokenRenewsSilently() {
        var lists = 0
        val transport = FakeTransport { _, url ->
            when {
                url.contains("liveBroadcasts") ->
                    ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                url.contains("liveChat") -> {
                    lists++
                    if (lists == 1) {
                        HttpTransport.Result(
                            401,
                            "{\"error\":{\"code\":401,\"message\":\"bad\",\"errors\":[{\"reason\":\"authError\"}]}}"
                        )
                    } else {
                        ok("{\"pollingIntervalMillis\":60000,\"items\":[]}")
                    }
                }
                else -> HttpTransport.Result(404, "{}")
            }
        }
        val supplier = FakeSupplier()
        supplier.script.add(SilentAuth.Granted("old"))
        supplier.script.add(SilentAuth.Granted("new"))
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, supplier)
        provider.start(host)
        try {
            assertEquals(ChatConnectionState.LIVE, firstTerminal(host))
            assertEquals(listOf("old"), supplier.drops)
            assertTrue(transport.authHeaders.contains("Bearer new"))
            val tokens = (provider.authState as ChatDeviceAuth.State.Authorized).tokens
            assertEquals("new", tokens.accessToken)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun revokedGrantHaltsThenFreshGrantResurrects() {
        var lists = 0
        val transport = FakeTransport { _, url ->
            when {
                url.contains("liveBroadcasts") ->
                    ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                url.contains("liveChat") -> {
                    lists++
                    if (lists == 1) {
                        HttpTransport.Result(
                            401,
                            "{\"error\":{\"code\":401,\"message\":\"bad\",\"errors\":[{\"reason\":\"authError\"}]}}"
                        )
                    } else {
                        ok("{\"pollingIntervalMillis\":60000,\"items\":[]}")
                    }
                }
                else -> HttpTransport.Result(404, "{}")
            }
        }
        val supplier = FakeSupplier()
        supplier.script.add(SilentAuth.Granted("old"))
        supplier.script.add(SilentAuth.NeedsInteraction)
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, supplier)
        provider.start(host)
        try {
            assertEquals(ChatConnectionState.ERROR, firstTerminal(host))
            assertTrue(provider.authState is ChatDeviceAuth.State.Failed)
            // Halted loop, no hot spin: no more states arrive.
            assertEquals(null, host.events.poll(500, TimeUnit.MILLISECONDS))
            // A fresh interactive grant resurrects the worker.
            supplier.fallback = SilentAuth.Granted("fresh")
            provider.onInteractiveGrant("fresh")
            assertEquals(ChatConnectionState.LIVE, firstTerminal(host))
        } finally {
            provider.stop()
        }
    }

    @Test
    fun unlinkClearsAndDropsCached() {
        val supplier = FakeSupplier(SilentAuth.Granted("tok9"))
        val provider = YouTubeChatProvider(FakeTransport(), supplier)
        provider.onInteractiveGrant("tok9")
        assertTrue(provider.authState is ChatDeviceAuth.State.Authorized)
        provider.unlink()
        assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        val deadline = System.currentTimeMillis() + 2_000L
        while (System.currentTimeMillis() < deadline && supplier.drops.isEmpty()) {
            Thread.sleep(50L)
        }
        assertEquals(listOf("tok9"), supplier.drops)
    }

    @Test
    fun transientSupplierFailureParksAndRetries() {
        val transport = FakeTransport(liveHandler())
        val supplier = FakeSupplier()
        supplier.script.add(SilentAuth.Failed("binder hiccup"))
        supplier.fallback = SilentAuth.Granted("late")
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, supplier)
        provider.start(host)
        try {
            // RECONNECTING first (park 15s is interruptible only by
            // stop — instead we assert the park post, then stop).
            assertEquals(
                ChatConnectionState.RECONNECTING,
                awaitState(host, ChatConnectionState.RECONNECTING, ChatConnectionState.LIVE).first
            )
        } finally {
            provider.stop()
        }
    }

    /**
     * Exactly one worker per provider.
     *
     * start() + beginLink() + a grant each used to spawn a fresh
     * thread, leaving several loops polling YouTube at once:
     * duplicate messages, out-of-order state posts, and the
     * "wake and recheck" interrupt landing on the wrong thread
     * while older loops slept out their park.
     */
    @Test
    fun repeatedStartAndLinkNeverRunTwoWorkers() {
        val transport = FakeTransport(liveHandler())
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier(SilentAuth.NeedsInteraction))
        provider.start(host)
        try {
            assertEquals(ChatConnectionState.ERROR, firstTerminal(host))
            // Arm, then arm again: only a wake-up, never a new loop.
            provider.beginLink()
            provider.beginLink()
            assertEquals(
                ChatConnectionState.CONNECTING,
                awaitState(host, ChatConnectionState.CONNECTING).first
            )
            provider.onInteractiveGrant("tok-one")
            assertEquals(ChatConnectionState.LIVE, firstTerminal(host))

            // One worker means one set of requests per cycle. Drain
            // whatever is queued, then confirm a single chat-API
            // conversation rather than several racing ones: the
            // worker sleeps on pollingIntervalMillis, so no burst of
            // duplicate liveChat reads should appear.
            val before = transport.calls.count { it.contains("liveChat") }
            Thread.sleep(300)
            val after = transport.calls.count { it.contains("liveChat") }
            assertTrue(
                "duplicate workers would each poll: $before -> $after " +
                    "(${transport.calls.size} calls)",
                after - before <= 2
            )
            // And the account is authorized exactly once, from the
            // granted token — never a stale or competing grant.
            assertTrue(transport.authHeaders.all { it == null || it == "Bearer tok-one" })
        } finally {
            provider.stop()
        }
        // stop() must leave nothing running.
        val settled = transport.calls.size
        Thread.sleep(200)
        assertEquals(
            "a worker outlived stop()",
            settled,
            transport.calls.size
        )
    }
}
