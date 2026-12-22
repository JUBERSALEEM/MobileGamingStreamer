package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class YouTubeChatNetworkChangeTest {
    private class NetworkChanges : ChatNetworkChangeSource {
        @Volatile private var listener: (() -> Unit)? = null
        @Volatile var closed = false
            private set
        override fun register(listener: () -> Unit): AutoCloseable {
            this.listener = listener
            return AutoCloseable { closed = true; this.listener = null }
        }
        fun fire() { listener?.invoke() }
    }

    private class Stream : YouTubeChatStream {
        @Volatile private var active = false
        val starts = AtomicInteger()
        val firstStart = CountDownLatch(1)
        val secondStart = CountDownLatch(1)
        override val open: Boolean get() = active
        override val connectionState: YouTubeChatStream.ConnectionState
            get() = if (active) YouTubeChatStream.ConnectionState.READY else YouTubeChatStream.ConnectionState.CLOSED
        override fun start(token: String, chatId: String, pageToken: String?) {
            active = true
            when (starts.incrementAndGet()) {
                1 -> firstStart.countDown()
                2 -> secondStart.countDown()
            }
        }
        override fun next(wallMs: Long): YouTubeChatApi.ApiOutcome<YouTubeChatApi.ChatPage>? = null
        override fun close() { active = false }
    }

    private class Host : ChatSessionHost {
        override fun wallMs() = System.currentTimeMillis()
        override fun elapsedMs() = System.nanoTime() / 1_000_000L
        override fun postMessage(message: ChatMessage) {}
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {}
        override fun postSend(send: ChatSend) {}
        override fun postNote(provider: ChatProviderId, key: String, value: String) {}
    }

    @Test
    fun activeDefaultNetworkChangeCancelsAndReopensOnlyTheChatRpc() {
        val network = NetworkChanges()
        val stream = Stream()
        val transport = object : HttpTransport {
            override fun wallMs() = System.currentTimeMillis()
            override fun get(url: String, headers: Map<String, String>): HttpTransport.Result = when {
                url.contains("/channels?") -> HttpTransport.Result(200, """{"items":[]}""")
                else -> HttpTransport.Result(200,
                    """{"items":[{"snippet":{"liveChatId":"CHAT"},"status":{"lifeCycleStatus":"live"}}]}""")
            }
            override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
            override fun postJson(url: String, headers: Map<String, String>, body: String): HttpTransport.Result? = null
        }
        val tokens = object : YouTubeTokenSupplier {
            override fun authorizeSilently() = SilentAuth.Granted("token")
            override fun dropCached(accessToken: String) {}
        }
        val provider = YouTubeChatProvider(transport, tokens, stream = stream, networkChanges = network)
        try {
            provider.start(Host())
            assertTrue(stream.firstStart.await(5, TimeUnit.SECONDS))
            network.fire()
            assertTrue("network switch did not prompt a fresh RPC", stream.secondStart.await(5, TimeUnit.SECONDS))
            assertEquals(2, stream.starts.get())
            assertEquals(1, provider.transportSnapshot(System.nanoTime() / 1_000_000L).networkChanges)
        } finally {
            provider.stop()
        }
        assertFalse(stream.open)
        assertTrue(network.closed)
    }
}
