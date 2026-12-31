package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class YouTubeChatFallbackIntegrationTest {
    private class Wire : HttpTransport {
        val listRequests = AtomicInteger()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result {
            return when {
                url.contains("/channels?") -> HttpTransport.Result(
                    200, """{"items":[{"snippet":{"title":"Test channel"}}]}"""
                )
                url.contains("/liveBroadcasts?") -> HttpTransport.Result(
                    200, """{"items":[{"snippet":{"liveChatId":"CHAT"},"status":{"lifeCycleStatus":"live"}}]}"""
                )
                url.contains("/liveChat/messages") -> {
                    listRequests.incrementAndGet()
                    // The same message was already delivered by gRPC. A fallback replay must be dropped.
                    HttpTransport.Result(200, """{"items":[{"id":"m1","snippet":{"type":"textMessageEvent","textMessageDetails":{"messageText":"hello"}},"authorDetails":{"displayName":"A"}}],"nextPageToken":"rest-token","pollingIntervalMillis":5000}""")
                }
                else -> HttpTransport.Result(404, "{}")
            }
        }
        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
    }

    private class FlakyStream : YouTubeChatStream {
        @Volatile private var active = false
        private val startsCounter = AtomicInteger()
        private var readsInCurrentCall = 0
        val starts: Int get() = startsCounter.get()
        override val open: Boolean get() = active
        override val connectionState: YouTubeChatStream.ConnectionState
            get() = if (active) YouTubeChatStream.ConnectionState.READY else YouTubeChatStream.ConnectionState.CLOSED

        override fun start(token: String, chatId: String, pageToken: String?) {
            startsCounter.incrementAndGet()
            readsInCurrentCall = 0
            active = true
        }

        override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? {
            readsInCurrentCall += 1
            return when {
                startsCounter.get() == 1 && readsInCurrentCall == 1 -> YouTubeChatApi.ApiOutcome.Ok(
                    YouTubeChatApi.ChatPage(
                        listOf(ChatMessage("m1", ChatProviderId.YOUTUBE, "A", "hello", wallMs)),
                        nextPageToken = "grpc-token", pollDelayMs = 0L, offline = false
                    )
                )
                startsCounter.get() <= 2 -> YouTubeChatApi.ApiOutcome.TransportFailed
                else -> null
            }
        }

        override fun close() { active = false }
    }

    private class ServerClosedStream : YouTubeChatStream {
        @Volatile private var active = false
        val starts = AtomicInteger()
        private var readCount = 0
        override val open: Boolean get() = active
        override val connectionState: YouTubeChatStream.ConnectionState
            get() = if (active) YouTubeChatStream.ConnectionState.READY else YouTubeChatStream.ConnectionState.CLOSED

        override fun start(token: String, chatId: String, pageToken: String?) {
            starts.incrementAndGet()
            readCount = 0
            active = true
        }

        override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? {
            return if (readCount++ == 0) {
                YouTubeChatApi.ApiOutcome.Ok(
                    YouTubeChatApi.ChatPage(
                        listOf(ChatMessage("m1", ChatProviderId.YOUTUBE, "A", "hello", wallMs)),
                        nextPageToken = "grpc-token", pollDelayMs = 0L, offline = false
                    )
                )
            } else {
                YouTubeChatApi.ApiOutcome.Error(
                    YouTubeChatApi.ApiError(
                        200, "stream_SERVER_CLOSED", "YouTube ended this short-lived chat stream.",
                        "liveChatMessages.streamList"
                    )
                )
            }
        }

        override fun close() { active = false }
    }

    private class Host : ChatSessionHost {
        val messages = LinkedBlockingQueue<ChatMessage>()
        val states = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        val restNote = CountDownLatch(1)
        val restResponse = CountDownLatch(1)
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun elapsedMs(): Long = System.nanoTime() / 1_000_000L
        override fun postMessage(message: ChatMessage) { messages.offer(message) }
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {
            states.offer(state to reason)
        }
        override fun postSend(send: ChatSend) {}
        override fun postNote(provider: ChatProviderId, key: String, value: String) {
            if (key == "chat_transport" && value == "REST list fallback") restNote.countDown()
            if (key == "chat_transport_metrics" && value.contains("restRequests=1")) restResponse.countDown()
        }
    }

    private val tokens = object : YouTubeTokenSupplier {
        override fun authorizeSilently() = SilentAuth.Granted("test-token")
        override fun dropCached(accessToken: String) {}
    }

    @Test
    fun cleanServerCloseAfterAStreamPageEntersRestFallbackWithoutRapidReopen() {
        val wire = Wire()
        val stream = ServerClosedStream()
        val host = Host()
        val provider = YouTubeChatProvider(wire, tokens, stream = stream)
        try {
            provider.start(host)
            assertEquals("hello", host.messages.poll(5, TimeUnit.SECONDS)?.text)
            assertTrue("clean server close did not select REST fallback",
                host.restNote.await(5, TimeUnit.SECONDS))
            assertTrue("REST fallback request did not complete",
                host.restResponse.await(3, TimeUnit.SECONDS))
            assertNull("the REST replay must be filtered", host.messages.poll(150, TimeUnit.MILLISECONDS))

            assertEquals(1, stream.starts.get())
            val transport = provider.transportSnapshot(host.elapsedMs())
            assertEquals(1, transport.grpcOpenAttempts)
            assertEquals(1, transport.grpcFailures)
            assertEquals(1, transport.restRequests)
            assertEquals(1, transport.fallbackTransitions)
            val requests = provider.apiRequestSnapshot()
            assertEquals(4, requests.transportAttempts) // channel + broadcast + one stream + one REST page
            assertEquals(12, requests.estimatedUnits)
            assertEquals(0, requests.pendingAttempts)
            assertEquals(0, requests.externallyConfirmedRequests)
        } finally {
            provider.stop()
        }
        assertFalse(stream.open)
    }

    @Test
    fun transientGrpcFailuresSwitchToRestAndReplayDedupesAcrossTransports() {
        // Touch the lazily loaded auth/outcome variants on the test thread so
        // the provider's short asynchronous fallback deadline measures policy,
        // not class verification on its first Error/TransportFailed branch.
        val warmTokens = ChatDeviceAuth.Tokens("warmup", null, Long.MAX_VALUE)
        assertFalse(ChatDeviceAuth.needsRefresh(warmTokens, System.currentTimeMillis()))
        val warmError = YouTubeChatApi.ApiOutcome.Error(YouTubeChatApi.ApiError(503, "serverError", "warmup"))
        assertEquals(503, warmError.error.code)
        val warmFailure = YouTubeChatApi.ApiOutcome.TransportFailed
        assertTrue(warmFailure === YouTubeChatApi.ApiOutcome.TransportFailed)
        val wire = Wire()
        val stream = FlakyStream()
        val host = Host()
        val provider = YouTubeChatProvider(wire, tokens, stream = stream)
        try {
            provider.start(host)
            assertEquals("hello", host.messages.poll(5, TimeUnit.SECONDS)?.text)
            val fallbackObserved = host.restNote.await(8, TimeUnit.SECONDS)
            assertTrue(
                "REST fallback did not occur: transport=${provider.transportSnapshot(host.elapsedMs())}, " +
                    "requests=${provider.apiRequestSnapshot()}, starts=${stream.starts}",
                fallbackObserved
            )
            assertTrue("REST list request did not complete", host.restResponse.await(3, TimeUnit.SECONDS))
            assertEquals(1, wire.listRequests.get())
            assertNull("the fallback replay must be filtered", host.messages.poll(150, TimeUnit.MILLISECONDS))

            val transport = provider.transportSnapshot(host.elapsedMs())
            assertEquals(2, transport.grpcOpenAttempts)
            assertEquals(2, transport.grpcFailures)
            assertEquals(1, transport.restRequests)
            assertEquals(1, transport.fallbackTransitions)
            assertFalse(transport.grpcConnected)

            val requests = provider.apiRequestSnapshot()
            assertEquals(5, requests.reservations)
            assertEquals(17, requests.estimatedUnits)
            assertEquals(5, requests.transportAttempts)
            assertEquals(4, requests.observedResponses)
            assertEquals(1, requests.ambiguousAttempts)
            assertEquals(0, requests.externallyConfirmedRequests)
            assertEquals(0, requests.pendingAttempts)
        } finally {
            provider.stop()
        }
        assertFalse(stream.open)
    }
}
