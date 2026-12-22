package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class YouTubeChatLifecycleFenceTest {
    private class Wire : HttpTransport {
        val resolveCalls = AtomicInteger()
        val firstResolveStarted = CountDownLatch(1)
        val releaseFirstResolve = CountDownLatch(1)
        val oldChatListCalls = AtomicInteger()

        override fun wallMs(): Long = System.currentTimeMillis()

        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result = when {
            url.contains("/channels?") -> HttpTransport.Result(200, """{"items":[]}""")
            url.contains("/liveBroadcasts?") -> {
                val call = resolveCalls.incrementAndGet()
                val chatId = if (call == 1) {
                    firstResolveStarted.countDown()
                    awaitIgnoringInterrupt(releaseFirstResolve)
                    "OLD-CHAT"
                } else {
                    "NEW-CHAT"
                }
                HttpTransport.Result(
                    200,
                    """{"items":[{"snippet":{"liveChatId":"$chatId"},"status":{"lifeCycleStatus":"live"}}]}"""
                )
            }
            url.contains("/liveChat/messages") -> {
                val old = url.contains("liveChatId=OLD-CHAT")
                if (old) oldChatListCalls.incrementAndGet()
                val messageId = if (old) "old-message" else "new-message"
                val text = if (old) "stale session" else "current session"
                HttpTransport.Result(
                    200,
                    """{"items":[{"id":"$messageId","snippet":{"type":"textMessageEvent","textMessageDetails":{"messageText":"$text"}},"authorDetails":{"displayName":"A"}}],"pollingIntervalMillis":5000}"""
                )
            }
            else -> HttpTransport.Result(404, "{}")
        }

        private fun awaitIgnoringInterrupt(latch: CountDownLatch) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (latch.count > 0L) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return
                try {
                    latch.await(remaining, TimeUnit.NANOSECONDS)
                } catch (_: InterruptedException) {
                    // Model an HTTP transport that completes after cancellation; the
                    // provider's generation fence, not cooperative cancellation, must
                    // prevent the stale response from binding the old chat.
                }
            }
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
    }

    private class DirectWire : HttpTransport {
        val lookupIds = java.util.concurrent.CopyOnWriteArrayList<String>()
        val oldLookupStarted = CountDownLatch(1)
        val releaseOldLookup = CountDownLatch(1)
        val oldChatListCalls = AtomicInteger()

        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result = when {
            url.contains("/channels?") -> HttpTransport.Result(200, """{"items":[]}""")
            url.contains("/liveBroadcasts?") -> {
                val id = if (url.contains("id=OLD-BROADCAST")) "OLD-BROADCAST" else "NEW-BROADCAST"
                lookupIds += id
                if (id == "OLD-BROADCAST") {
                    oldLookupStarted.countDown()
                    awaitIgnoringInterrupt(releaseOldLookup)
                }
                val chatId = if (id == "OLD-BROADCAST") "OLD-CHAT" else "NEW-CHAT"
                HttpTransport.Result(200,
                    """{"items":[{"snippet":{"liveChatId":"$chatId"},"status":{"lifeCycleStatus":"live"}}]}""")
            }
            url.contains("/liveChat/messages") -> {
                val old = url.contains("liveChatId=OLD-CHAT")
                if (old) oldChatListCalls.incrementAndGet()
                val text = if (old) "stale direct chat" else "replacement direct chat"
                val messageId = if (old) "old-direct-message" else "new-direct-message"
                HttpTransport.Result(200,
                    """{"items":[{"id":"$messageId","snippet":{"type":"textMessageEvent","textMessageDetails":{"messageText":"$text"}},"authorDetails":{"displayName":"A"}}],"pollingIntervalMillis":5000}""")
            }
            else -> HttpTransport.Result(404, "{}")
        }

        private fun awaitIgnoringInterrupt(latch: CountDownLatch) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (latch.count > 0L) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return
                try { latch.await(remaining, TimeUnit.NANOSECONDS) } catch (_: InterruptedException) { }
            }
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
    }

    private class StaleResponseWire : HttpTransport {
        val oldListStarted = CountDownLatch(1)
        val releaseOldList = CountDownLatch(1)
        val oldListCalls = AtomicInteger()

        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result = when {
            url.contains("/channels?") -> HttpTransport.Result(200, """{"items":[]}""")
            url.contains("/liveBroadcasts?") -> {
                val directReplacement = url.contains("id=NEW-BROADCAST")
                val chatId = if (directReplacement) "NEW-CHAT" else "OLD-CHAT"
                HttpTransport.Result(200,
                    """{"items":[{"snippet":{"liveChatId":"$chatId"},"status":{"lifeCycleStatus":"live"}}]}""")
            }
            url.contains("/liveChat/messages") -> {
                val old = url.contains("liveChatId=OLD-CHAT")
                if (old) {
                    oldListCalls.incrementAndGet()
                    oldListStarted.countDown()
                    awaitIgnoringInterrupt(releaseOldList)
                }
                val id = if (old) "stale-list-message" else "replacement-list-message"
                val text = if (old) "stale response" else "replacement response"
                HttpTransport.Result(200,
                    """{"items":[{"id":"$id","snippet":{"type":"textMessageEvent","textMessageDetails":{"messageText":"$text"}},"authorDetails":{"displayName":"A"}}],"pollingIntervalMillis":5000}""")
            }
            else -> HttpTransport.Result(404, "{}")
        }

        private fun awaitIgnoringInterrupt(latch: CountDownLatch) {
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (latch.count > 0L) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) return
                try { latch.await(remaining, TimeUnit.NANOSECONDS) } catch (_: InterruptedException) { }
            }
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
    }

    private class Host : ChatSessionHost {
        val messages = LinkedBlockingQueue<ChatMessage>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun elapsedMs(): Long = System.nanoTime() / 1_000_000L
        override fun postMessage(message: ChatMessage) { messages.offer(message) }
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {}
        override fun postSend(send: ChatSend) {}
        override fun postNote(provider: ChatProviderId, key: String, value: String) {}
    }

    @Test
    fun nonDirectSessionModeChangeFencesAnInFlightStrictResolve() {
        val wire = Wire()
        val host = Host()
        val tokens = object : YouTubeTokenSupplier {
            override fun authorizeSilently() = SilentAuth.Granted("token")
            override fun dropCached(accessToken: String) {}
        }
        val provider = YouTubeChatProvider(wire, tokens)
        try {
            provider.start(host)
            assertTrue("initial resolver did not start", wire.firstResolveStarted.await(5, TimeUnit.SECONDS))

            // This YouTube-ingest session has no Direct broadcast id. It still
            // changes the chat lifecycle and must invalidate the old resolver.
            provider.bindSessionMode(
                ChatSessionMode.forSession(
                    directLeg = false,
                    outputUrls = listOf("rtmp://a.rtmp.youtube.com/live2/key"),
                    startedWallMs = 2L
                )
            )
            wire.releaseFirstResolve.countDown()

            val message = host.messages.poll(5, TimeUnit.SECONDS)
            assertEquals("current session", message?.text)
            assertEquals(2, wire.resolveCalls.get())
            assertEquals(0, wire.oldChatListCalls.get())
        } finally {
            wire.releaseFirstResolve.countDown()
            provider.stop()
        }
    }

    @Test
    fun directBroadcastReplacementFencesAnInFlightExactBroadcastResolve() {
        val wire = DirectWire()
        val host = Host()
        val tokens = object : YouTubeTokenSupplier {
            override fun authorizeSilently() = SilentAuth.Granted("token")
            override fun dropCached(accessToken: String) {}
        }
        val provider = YouTubeChatProvider(wire, tokens)
        try {
            provider.bindSessionMode(ChatSessionMode.forSession(
                directLeg = true,
                outputUrls = emptyList(),
                startedWallMs = 10L,
                directBroadcastId = "OLD-BROADCAST"
            ))
            provider.start(host)
            assertTrue("Direct resolver did not start", wire.oldLookupStarted.await(5, TimeUnit.SECONDS))

            provider.bindSessionMode(ChatSessionMode.forSession(
                directLeg = true,
                outputUrls = emptyList(),
                startedWallMs = 11L,
                directBroadcastId = "NEW-BROADCAST"
            ))
            wire.releaseOldLookup.countDown()

            val message = host.messages.poll(5, TimeUnit.SECONDS)
            assertEquals("replacement direct chat", message?.text)
            assertEquals(listOf("OLD-BROADCAST", "NEW-BROADCAST"), wire.lookupIds.toList())
            assertEquals(0, wire.oldChatListCalls.get())
        } finally {
            wire.releaseOldLookup.countDown()
            provider.stop()
        }
    }

    @Test
    fun lateRestPageAfterReplacementIsRejectedBeforeDelivery() {
        val wire = StaleResponseWire()
        val host = Host()
        val tokens = object : YouTubeTokenSupplier {
            override fun authorizeSilently() = SilentAuth.Granted("token")
            override fun dropCached(accessToken: String) {}
        }
        val provider = YouTubeChatProvider(wire, tokens)
        try {
            provider.bindSessionMode(ChatSessionMode.forSession(
                directLeg = false,
                outputUrls = listOf("rtmp://a.rtmp.youtube.com/live2/key"),
                startedWallMs = 20L
            ))
            provider.start(host)
            assertTrue("old chat list did not start", wire.oldListStarted.await(5, TimeUnit.SECONDS))
            provider.bindSessionMode(ChatSessionMode.forSession(
                directLeg = true,
                outputUrls = emptyList(),
                startedWallMs = 21L,
                directBroadcastId = "NEW-BROADCAST"
            ))
            wire.releaseOldList.countDown()

            assertEquals("replacement response", host.messages.poll(5, TimeUnit.SECONDS)?.text)
            assertEquals(1, wire.oldListCalls.get())
            assertEquals(null, host.messages.poll(150, TimeUnit.MILLISECONDS)?.text)
        } finally {
            wire.releaseOldList.countDown()
            provider.stop()
        }
    }

    @Test
    fun stopDuringInFlightRestRequestRejectsTheLateResponse() {
        val wire = StaleResponseWire()
        val host = Host()
        val tokens = object : YouTubeTokenSupplier {
            override fun authorizeSilently() = SilentAuth.Granted("token")
            override fun dropCached(accessToken: String) {}
        }
        val provider = YouTubeChatProvider(wire, tokens)
        try {
            provider.bindSessionMode(ChatSessionMode.forSession(
                directLeg = false,
                outputUrls = listOf("rtmp://a.rtmp.youtube.com/live2/key"),
                startedWallMs = 30L
            ))
            provider.start(host)
            assertTrue("chat list did not start", wire.oldListStarted.await(5, TimeUnit.SECONDS))
            provider.stop()
            wire.releaseOldList.countDown()
            assertEquals(null, host.messages.poll(250, TimeUnit.MILLISECONDS)?.text)
        } finally {
            wire.releaseOldList.countDown()
            provider.stop()
        }
    }
}
