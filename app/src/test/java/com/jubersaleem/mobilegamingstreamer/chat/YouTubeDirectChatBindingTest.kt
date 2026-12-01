package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression: Direct YouTube chat must bind to the exact provisioned
 * broadcast's liveChatId. It must never fall back to a channel-wide
 * mine=true pick, which can attach to the wrong broadcast.
 */
class YouTubeDirectChatBindingTest {

    private class FakeTransport(
        var handler: (method: String, url: String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            synchronized(calls) { calls.add("GET $url") }
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? {
            synchronized(calls) { calls.add("POST $url") }
            return handler("POST", url)
        }

        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? {
            synchronized(calls) { calls.add("POST $url") }
            return handler("POST", url)
        }

        fun snapshot(): List<String> = synchronized(calls) { calls.toList() }
    }

    private class FakeSupplier : YouTubeTokenSupplier {
        override fun authorizeSilently(): SilentAuth = SilentAuth.Granted("tok")
        override fun dropCached(accessToken: String) {}
    }

    private class FakeHost : ChatSessionHost {
        val states = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        val messages = LinkedBlockingQueue<ChatMessage>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun elapsedMs(): Long = System.currentTimeMillis()
        override fun postMessage(message: ChatMessage) { messages.offer(message) }
        override fun postSend(send: ChatSend) {}
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {
            states.offer(state to reason)
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {}
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    private fun awaitMessage(host: FakeHost, timeoutMs: Long): ChatMessage? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val msg = host.messages.poll(100L, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (msg != null) return msg
        }
        return null
    }

    @Test
    fun directSessionBindsToExactBroadcastChatId() {
        val transport = FakeTransport(handler = { _, url ->
            when {
                url.contains("channels?") -> ok("""{"items":[{"snippet":{"title":"Gamer"}}]}""")
                url.contains("liveBroadcasts?") && url.contains("id=BC_DIRECT") ->
                    ok("""{"items":[{"snippet":{"liveChatId":"CHAT_DIRECT"},"status":{"lifeCycleStatus":"live"}}]}""")
                url.startsWith("https://www.googleapis.com/youtube/v3/liveChat/messages?") &&
                    url.contains("liveChatId=CHAT_DIRECT") ->
                    ok(
                        """{"items":[{"id":"m1","snippet":{"type":"textMessageEvent","liveChatId":"CHAT_DIRECT",
                           "textMessageDetails":{"messageText":"hi"},"publishedAt":"2026-01-01T00:00:00Z"},
                           "authorDetails":{"displayName":"A"}}],"pollingIntervalMillis":5000,"nextPageToken":"n1"}"""
                    )
                url.contains("/youtube/v3/liveChatMessages") ->
                    HttpTransport.Result(599, "legacy route must not be used")
                url.startsWith("https://www.googleapis.com/youtube/v3/liveChat/messages?") ->
                    ok("""{"items":[],"pollingIntervalMillis":5000}""")
                else -> HttpTransport.Result(404, "{}")
            }
        })
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        try {
            provider.bindSessionMode(
                ChatSessionMode.forSession(
                    directLeg = true,
                    outputUrls = emptyList(),
                    startedWallMs = 1L,
                    directBroadcastId = "BC_DIRECT"
                )
            )
            provider.start(host)
            val msg = awaitMessage(host, 15_000L)
            assertTrue("should receive message from bound chat", msg != null)
            val calls = transport.snapshot()
            assertTrue(
                "must fetch exact broadcast chat by id",
                calls.any { it.contains("liveBroadcasts?") && it.contains("id=BC_DIRECT") }
            )
            assertFalse(
                "must not resolve by channel-wide mine=true list",
                calls.any { it.contains("liveBroadcasts?") && it.contains("mine=true") && !it.contains("id=BC_DIRECT") }
            )
        } finally {
            provider.stop()
        }
    }

    @Test
    fun directSessionDoesNotFallBackToOtherBroadcastChat() {
        val transport = FakeTransport(handler = { _, url ->
            when {
                url.contains("channels?") -> ok("""{"items":[{"snippet":{"title":"Gamer"}}]}""")
                url.contains("liveBroadcasts?") && url.contains("id=BC_DIRECT") ->
                    ok("""{"items":[{"snippet":{},"status":{"lifeCycleStatus":"testing"}}]}""")
                url.contains("liveBroadcasts?") && url.contains("mine=true") ->
                    ok("""{"items":[{"snippet":{"liveChatId":"CHAT_OTHER"},"status":{"lifeCycleStatus":"live"}}]}""")
                else -> HttpTransport.Result(404, "{}")
            }
        })
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        try {
            provider.bindSessionMode(
                ChatSessionMode.forSession(
                    directLeg = true,
                    outputUrls = emptyList(),
                    startedWallMs = 1L,
                    directBroadcastId = "BC_DIRECT"
                )
            )
            provider.start(host)
            Thread.sleep(4_000L)
            val calls = transport.snapshot()
            assertFalse(
                "must not fall back to mine=true chat when bound broadcast has no chat yet",
                calls.any { it.contains("liveChat/messages") && it.contains("CHAT_OTHER") }
            )
            assertFalse(
                "must not resolve channel-wide when direct broadcast id is bound",
                calls.any { it.contains("liveBroadcasts?") && it.contains("mine=true") && !it.contains("id=BC_DIRECT") }
            )
        } finally {
            provider.stop()
        }
    }
}
