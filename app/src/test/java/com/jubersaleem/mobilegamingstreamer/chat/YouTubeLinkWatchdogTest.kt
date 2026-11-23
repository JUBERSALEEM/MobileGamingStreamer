package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Link stuck-guard: an armed YouTube link nobody completes must
 * fail itself (bounded CONNECTING) instead of posting "Waiting for
 * Google sign-in…" forever. Pins the pure expiry math plus the
 * worker behavior at both extremes (immediate timeout, no timeout).
 */
class YouTubeLinkWatchdogTest {
    private class FakeTransport : HttpTransport {
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? = null
        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? = null
        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? = null

        override fun wallMs(): Long = System.currentTimeMillis()
    }

    private class FakeSupplier(var fallback: SilentAuth = SilentAuth.NeedsInteraction) :
        YouTubeTokenSupplier {
        override fun authorizeSilently(): SilentAuth = fallback
        override fun dropCached(accessToken: String) { }
    }

    private class FakeHost : ChatSessionHost {
        val events = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        override fun postMessage(message: ChatMessage) { }
        override fun postSend(send: ChatSend) { }
        override fun postState(
            provider: ChatProviderId,
            state: ChatConnectionState,
            reason: String?
        ) {
            events += state to reason
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) { }
        override fun elapsedMs(): Long = System.currentTimeMillis()
        override fun wallMs(): Long = System.currentTimeMillis()
    }

    @Test
    fun expiryMathBoundsTheWait() {
        // At the deadline (and past it) the attempt is done.
        assertTrue(YouTubeChatProvider.linkWaitExpired(1_000L, 1_000L, 0L))
        assertTrue(YouTubeChatProvider.linkWaitExpired(1_000L, 181_000L, 180_000L))
        assertTrue(YouTubeChatProvider.linkWaitExpired(1_000L, 500_000L, 180_000L))
        // Before the deadline it waits.
        assertFalse(YouTubeChatProvider.linkWaitExpired(1_000L, 180_999L, 180_000L))
        // Never armed (or a disabled guard) never expires.
        assertFalse(YouTubeChatProvider.linkWaitExpired(0L, 500_000L, 180_000L))
        assertFalse(YouTubeChatProvider.linkWaitExpired(1_000L, 500_000L, -1L))
    }

    @Test
    fun uncompletedLinkFailsItselfWithRetryGuidance() {
        val host = FakeHost()
        val provider = YouTubeChatProvider(
            FakeTransport(), FakeSupplier(), linkTimeoutMs = 0L
        )
        provider.start(host)
        try {
            // Pre-link park, then arm with nobody completing.
            awaitState(host, ChatConnectionState.ERROR)
            provider.beginLink()
            // Immediate expiry: ERROR with the timeout reason (no
            // CONNECTING wait — the guard trips before the wait post).
            val expired = awaitReason(host, YouTubeChatProvider.LINK_TIMEOUT_REASON)
            assertEquals(ChatConnectionState.ERROR, expired.first)
            assertTrue(provider.authState is ChatDeviceAuth.State.Failed)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun freshLinkKeepsWaiting() {
        val host = FakeHost()
        val provider = YouTubeChatProvider(
            FakeTransport(), FakeSupplier(), linkTimeoutMs = Long.MAX_VALUE
        )
        provider.start(host)
        try {
            awaitState(host, ChatConnectionState.ERROR)
            provider.beginLink()
            assertEquals(
                ChatConnectionState.CONNECTING,
                awaitState(host, ChatConnectionState.CONNECTING).first
            )
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun lateGrantWinsOverExpiry() {
        val host = FakeHost()
        val provider = YouTubeChatProvider(
            FakeTransport(), FakeSupplier(), linkTimeoutMs = 0L
        )
        provider.start(host)
        try {
            awaitState(host, ChatConnectionState.ERROR)
            provider.beginLink()
            awaitReason(host, YouTubeChatProvider.LINK_TIMEOUT_REASON)
            // The picker answered after the guard tripped: the fresh
            // consent still authorizes (the worker proceeds from it).
            provider.onInteractiveGrant("late-token")
            assertTrue(provider.authState is ChatDeviceAuth.State.Authorized)
        } finally {
            provider.stop()
        }
    }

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

    private fun awaitReason(host: FakeHost, reason: String): Pair<ChatConnectionState, String?> {
        while (true) {
            val event = host.events.poll(5, TimeUnit.SECONDS)
                ?: throw AssertionError("timed out waiting for reason \"$reason\"")
            if (event.second == reason) return event
        }
    }
}
