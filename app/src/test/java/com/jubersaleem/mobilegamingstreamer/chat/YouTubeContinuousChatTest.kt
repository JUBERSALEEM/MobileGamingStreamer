package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class YouTubeContinuousChatTest {
    private class Wire : HttpTransport {
        val polls = AtomicInteger()
        val identityCalls = AtomicInteger()
        var identityBody = """{"items":[{"snippet":{"title":"Test"}}]}"""
        override fun wallMs() = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result {
            if (url.contains("/liveChat/messages")) polls.incrementAndGet()
            return HttpTransport.Result(200, if (url.contains("channels?")) {
                identityCalls.incrementAndGet(); identityBody
            } else
                """{"items":[{"snippet":{"liveChatId":"CHAT"},"status":{"lifeCycleStatus":"live"}}]}""")
        }
        override fun postForm(url: String, fields: Map<String, String>) = null
        override fun postJson(url: String, headers: Map<String, String>, body: String) = HttpTransport.Result(200, """{"id":"sent"}""")
    }
    private class Stream : YouTubeChatStream {
        @Volatile override var open = false
        val starts = LinkedBlockingQueue<String?>()
        val pages = LinkedBlockingQueue<YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>>()
        val reads = AtomicInteger()
        override fun start(token: String, chatId: String, pageToken: String?) { open = true; starts.offer(pageToken ?: "initial") }
        override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? {
            reads.incrementAndGet()
            return pages.poll(10, TimeUnit.MILLISECONDS)
        }
        override fun close() { open = false }
    }
    private class Host : ChatSessionHost {
        val messages = LinkedBlockingQueue<ChatMessage>()
        val sends = LinkedBlockingQueue<ChatSend>()
        override fun wallMs() = System.currentTimeMillis()
        override fun elapsedMs() = System.nanoTime() / 1_000_000
        override fun postMessage(message: ChatMessage) { messages.offer(message) }
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {}
        override fun postSend(send: ChatSend) { sends.offer(send) }
        override fun postNote(provider: ChatProviderId, key: String, value: String) {}
    }
    private val tokens = object : YouTubeTokenSupplier {
        override fun authorizeSilently() = SilentAuth.Granted("test")
        override fun dropCached(accessToken: String) {}
    }
    @Test fun continuousIdleReadsDoNotPollAndOutboxStillSends() {
        val wire = Wire(); val stream = Stream(); val host = Host()
        val provider = YouTubeChatProvider(wire, tokens, stream = stream)
        provider.bindSessionMode(ChatSessionMode.forSession(true, emptyList(), 1L, directBroadcastId = "BC"))
        try {
            provider.start(host)
            assertEquals("initial", stream.starts.poll(5, TimeUnit.SECONDS))
            stream.pages.offer(YouTubeChatApi.ApiOutcome.Ok(YouTubeChatApi.ChatPage(listOf(
                ChatMessage("m1", ChatProviderId.YOUTUBE, "A", "hello", 1)), "resume", 0, false)))
            assertEquals("hello", host.messages.poll(5, TimeUnit.SECONDS)?.text)
            provider.queueSend("reply")
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            var sent = false
            while (System.nanoTime() < deadline && !sent) sent = host.sends.poll(100, TimeUnit.MILLISECONDS)?.state == ChatSendState.SENT
            assertTrue(sent)
            assertTrue(stream.reads.get() > 1)
            assertEquals(0, wire.polls.get())
            assertTrue(stream.starts.isEmpty())
        } finally { provider.stop() }
        assertFalse(stream.open)
    }
    @Test fun absentIdentityDoesNotCauseAnApiCallOnEveryIdleRead() {
        val wire = Wire().apply { identityBody = """{"items":[]}""" }
        val stream = Stream(); val host = Host()
        val provider = YouTubeChatProvider(wire, tokens, stream = stream)
        provider.bindSessionMode(ChatSessionMode.forSession(true, emptyList(), 1L, directBroadcastId = "BC"))
        try {
            provider.start(host)
            assertEquals("initial", stream.starts.poll(5, TimeUnit.SECONDS))
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
            while (stream.reads.get() < 10 && System.nanoTime() < deadline) Thread.sleep(10)
            assertTrue(stream.reads.get() >= 10)
            assertEquals(1, wire.identityCalls.get())
            assertEquals(0, wire.polls.get())
        } finally { provider.stop() }
    }
    @Test fun reconnectResumesLastTokenWithoutListPolling() {
        val wire = Wire(); val stream = Stream(); val host = Host()
        val provider = YouTubeChatProvider(wire, tokens, stream = stream)
        provider.bindSessionMode(ChatSessionMode.forSession(true, emptyList(), 1L, directBroadcastId = "BC"))
        try {
            provider.start(host)
            assertEquals("initial", stream.starts.poll(5, TimeUnit.SECONDS))
            stream.pages.offer(YouTubeChatApi.ApiOutcome.Ok(YouTubeChatApi.ChatPage(emptyList(), "resume", 0, false)))
            stream.pages.offer(YouTubeChatApi.ApiOutcome.TransportFailed)
            assertEquals("resume", stream.starts.poll(8, TimeUnit.SECONDS))
            assertEquals(0, wire.polls.get())
        } finally { provider.stop() }
    }
}
