package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2d: a custom-only session window parks YouTube broadcast
 * resolution — the honest line posts once, `mine=true` never
 * fires, and clearing the window (or a YouTube window) resumes
 * resolving. Worker-level, no network, no Play services.
 */
class YouTubeSessionParkTest {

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

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? {
            synchronized(calls) { calls.add("POST $url") }
            return handler("POST", url)
        }

        fun resolveCalls(): List<String> =
            synchronized(calls) { calls.filter { it.contains("liveBroadcasts") } }
    }

    private class FakeSupplier : YouTubeTokenSupplier {
        override fun authorizeSilently(): SilentAuth = SilentAuth.Granted("tok")
        override fun dropCached(accessToken: String) {}
    }

    private class FakeHost : ChatSessionHost {
        val events = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun elapsedMs(): Long = System.currentTimeMillis()
        override fun postMessage(message: ChatMessage) {}
        override fun postSend(send: ChatSend) {}
        override fun postState(provider: ChatProviderId, state: ChatConnectionState, reason: String?) {
            events.offer(state to (reason ?: ""))
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {}
    }

    private fun ok(body: String) = HttpTransport.Result(200, body)

    private fun emptyResolveTransport() = FakeTransport(handler = { _, url ->
        when {
            url.contains("channels?") -> ok("{\"items\":[{\"snippet\":{\"title\":\"Gamer\"}}]}")
            url.contains("liveBroadcasts") -> ok("{\"items\":[]}")
            else -> HttpTransport.Result(404, "{}")
        }
    })

    private fun customOnly() = ChatSessionMode(
        hasYouTubeLeg = false, customOutputCount = 2, startedWallMs = 1L
    )

    private fun withYouTube() = ChatSessionMode(
        hasYouTubeLeg = true, customOutputCount = 1, startedWallMs = 1L
    )

    /** Poll [events] until the parked line lands (null past the deadline). */
    private fun awaitParked(host: FakeHost, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val event = host.events.poll(100L, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (event?.second == YouTubeChatProvider.PARKED_NO_YOUTUBE_LEG) return true
        }
        return false
    }

    private fun countParked(host: FakeHost): Int {
        return host.events.count { it.second == YouTubeChatProvider.PARKED_NO_YOUTUBE_LEG }
    }

    @Test
    fun customOnlyWindowParksResolutionWithZeroResolveCalls() {
        val transport = emptyResolveTransport()
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        try {
            provider.bindSessionMode(customOnly())
            provider.start(host)
            assertTrue("the park line must post", awaitParked(host, 10_000L))
            assertTrue(
                "no resolve may fire before the park",
                transport.resolveCalls().isEmpty()
            )
            // Ride out the first re-check tick (2s base + jitter):
            // the worker re-parks silently, never resolving.
            Thread.sleep(5_000L)
            assertTrue(
                "no resolve may fire while parked",
                transport.resolveCalls().isEmpty()
            )
            assertEquals(
                "the park line posts once per episode",
                0, countParked(host)
            )
        } finally {
            provider.stop()
        }
    }

    @Test
    fun clearingTheWindowResumesResolution() {
        val transport = emptyResolveTransport()
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        try {
            provider.bindSessionMode(customOnly())
            provider.start(host)
            assertTrue(awaitParked(host, 10_000L))
            provider.bindSessionMode(null)
            val deadline = System.currentTimeMillis() + 15_000L
            while (transport.resolveCalls().isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(100L)
            }
            assertTrue(
                "clearing the window must resume resolving",
                transport.resolveCalls().isNotEmpty()
            )
        } finally {
            provider.stop()
        }
    }

    @Test
    fun youTubeWindowResolvesOnTheFirstTick() {
        val transport = emptyResolveTransport()
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        try {
            provider.bindSessionMode(withYouTube())
            provider.start(host)
            val deadline = System.currentTimeMillis() + 10_000L
            while (transport.resolveCalls().isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(100L)
            }
            assertTrue(
                "a YouTube window must resolve without waiting",
                transport.resolveCalls().isNotEmpty()
            )
        } finally {
            provider.stop()
        }
    }

    @Test
    fun parkSurvivesAStopStartCycle() {
        val transport = emptyResolveTransport()
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier())
        try {
            provider.bindSessionMode(customOnly())
            provider.start(host)
            assertTrue(awaitParked(host, 10_000L))
            provider.stop()
            assertTrue(
                "no resolve across the first run",
                transport.resolveCalls().isEmpty()
            )
            provider.start(host)
            assertTrue("a revive mid-session must re-park", awaitParked(host, 10_000L))
            assertTrue(
                "no resolve across the revive either",
                transport.resolveCalls().isEmpty()
            )
        } finally {
            provider.stop()
        }
    }
}
