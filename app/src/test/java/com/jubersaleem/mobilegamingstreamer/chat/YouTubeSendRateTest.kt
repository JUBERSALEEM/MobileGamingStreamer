package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L-H2 (YouTube send rate gate) + L-H6 (monotonic elapsed clock).
 * Rapid taps used to spend 20 quota units per insert with no
 * spacing; the provider now spaces sends (5-burst, 1/10s refill,
 * 1.5s spacing — quota protection, not a YouTube-published limit)
 * and limited entries stay QUEUED for a later tick instead of
 * failing. The manager clock backing the gate is monotonic.
 */
class YouTubeSendRateTest {

    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        // The worker thread keeps polling while assertions read this
        // log: a plain MutableList threw ConcurrentModificationException
        // intermittently. Synchronized + snapshotted reads only; the
        // send assertions are unchanged.
        val calls: MutableList<String> =
            java.util.Collections.synchronizedList(mutableListOf())
        fun callsSnapshot(): List<String> = synchronized(calls) { calls.toList() }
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

    private class FakeSupplier(var grant: SilentAuth = SilentAuth.Granted("tok")) :
        YouTubeTokenSupplier {
        override fun authorizeSilently(): SilentAuth = grant
        override fun dropCached(accessToken: String) {}
    }

    /** An idle gRPC stream keeps this test focused on send spacing, not REST's 180 s floor. */
    private class FakeStream : YouTubeChatStream {
        @Volatile override var open = false
        private var firstPage = true

        override fun start(token: String, chatId: String, pageToken: String?) {
            open = true
            firstPage = true
        }

        override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? {
            if (!open || !firstPage) return null
            firstPage = false
            return YouTubeChatApi.ApiOutcome.Ok(
                YouTubeChatApi.ChatPage(emptyList(), null, 60_000L, offline = false)
            )
        }

        override fun close() {
            open = false
        }
    }

    private class FakeHost : ChatSessionHost {
        val events = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        val sends = LinkedBlockingQueue<ChatSend>()
        override fun postMessage(message: ChatMessage) {}
        override fun postSend(send: ChatSend) {
            sends += send
        }

        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {
            events += state to reason
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {}
        override fun elapsedMs(): Long = System.nanoTime() / 1_000_000L
        override fun wallMs(): Long = System.currentTimeMillis()
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    @Test fun youtubeLimiterSpacesAndCapsBursts() {
        var limiter = ChatRateLimiter.youtube().tryTake(10_000L)!!
        assertNull(limiter.tryTake(10_000L + 1_499L))
        limiter = limiter.tryTake(10_000L + 1_500L)!!
        // Burst: 5 sends fit, the 6th waits for refill.
        var now = 10_000L + 1_500L
        repeat(3) {
            now += 1_500L
            limiter = limiter.tryTake(now)!!
        }
        assertNull(limiter.tryTake(now + 1_500L))
        limiter = limiter.tryTake(now + 1_500L + 10_000L)!!
        assertNotNull(limiter)
    }

    @Test fun rapidSendsDrainAcrossTicksWithoutLoss() {
        val transport = FakeTransport { method, url ->
            when {
                url.contains("liveBroadcasts") ->
                    ok("{\"items\":[{\"snippet\":{\"liveChatId\":\"chat1\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                url.contains("/channels") ->
                    ok("{\"items\":[{\"snippet\":{\"title\":\"Me\"}}]}")
                method == "POST" &&
                    url.startsWith("https://www.googleapis.com/youtube/v3/liveChat/messages?part=snippet") ->
                    ok("{\"id\":\"mid\"}")
                url.contains("liveChat") ->
                    ok("{\"pollingIntervalMillis\":5000,\"items\":[]}")
                else -> HttpTransport.Result(404, "{}")
            }
        }
        val host = FakeHost()
        // Keep the worker active without REST polling so this pins the
        // limiter's 1.5 s spacing rather than the REST-only 180 s quota floor.
        val provider = YouTubeChatProvider(
            transport,
            FakeSupplier(),
            chatFreshnessMs = YouTubeChatApi.FRESHNESS_COMPAT_MS,
            stream = FakeStream()
        )
        val first = provider.queueSend("one")
        val second = provider.queueSend("two")
        provider.start(host)
        try {
            // First send goes out on the first tick.
            val sent1 = host.sends.poll(10, TimeUnit.SECONDS)!!
            assertEquals(ChatSendState.SENDING, sent1.state)
            val done1 = host.sends.poll(10, TimeUnit.SECONDS)!!
            assertEquals(first, done1.localId)
            assertEquals(ChatSendState.SENT, done1.state)
            // The limiter leaves the second entry queued until 1.5 s have
            // elapsed from the first send; it is not failed or dropped.
            assertNull(host.sends.poll(750, TimeUnit.MILLISECONDS))
            val sending2 = host.sends.poll(5, TimeUnit.SECONDS)!!
            assertEquals(second, sending2.localId)
            val done2 = host.sends.poll(5, TimeUnit.SECONDS)!!
            assertEquals(second, done2.localId)
            assertEquals(ChatSendState.SENT, done2.state)
            assertEquals(
                2,
                transport.callsSnapshot().count {
                    it.startsWith("POST https://www.googleapis.com/youtube/v3/liveChat/messages?part=snippet")
                }
            )
        } finally {
            provider.stop()
        }
    }

    @Test fun managerElapsedClockIsMonotonic() {
        val manager = ChatSessionManager(
            emptyMap(),
            MapChatManagerPrefs(),
            Executor { it.run() }
        )
        val host = manager.testHost()
        val first = host.elapsedMs()
        val second = host.elapsedMs()
        assertTrue(second >= first)
        // nanoTime-based uptime ms, not wall clock (wall is ~1.7e12;
        // uptime ms cannot reach that for decades).
        assertTrue(first < host.wallMs())
    }
}
