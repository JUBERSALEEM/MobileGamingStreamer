package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Interactive completion routing: the OAuth activity's
 * grant/denied/failed outcomes reach the YouTube provider through
 * the manager, which also revives a stopped-but-enabled provider —
 * a stop that raced the Google UI must not strand an Authorized
 * grant with no worker (that pair renders as a stuck CONNECTING).
 */
class ChatInteractiveCompletionTest {
    private val direct = Executor { it.run() }

    private class FakeTransport : HttpTransport {
        // The worker's FIRST call is delayed so the synchronous CONNECTING
        // post from start() is observable before the worker posts anything
        // (a dead transport makes the worker post RECONNECTING; that raced
        // the assert on slow CI JVMs). Later calls stay immediate.
        private val firstCall = java.util.concurrent.atomic.AtomicBoolean(true)
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            if (firstCall.compareAndSet(true, false)) {
                try { Thread.sleep(500) } catch (_: InterruptedException) { }
            }
            return null
        }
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

    private fun manager(
        provider: YouTubeChatProvider,
        enabled: Boolean
    ): ChatSessionManager {
        val prefs = MapChatManagerPrefs()
        prefs.setEnabled(ChatProviderId.YOUTUBE, enabled)
        return ChatSessionManager(
            mapOf(ChatProviderId.YOUTUBE to provider as ChatProvider),
            prefs,
            direct
        )
    }

    @Test
    fun grantRevivesStoppedEnabledProvider() {
        ChatBus.reset()
        val provider = YouTubeChatProvider(FakeTransport(), FakeSupplier())
        val mgr = manager(provider, enabled = true)
        try {
            // Stopped (never started): no worker, nothing posted.
            assertNull(ChatBus.current.providers[ChatProviderId.YOUTUBE])
            mgr.interactiveGrant(ChatProviderId.YOUTUBE, "tok1")
            // The grant lands AND the provider runs: start() posts
            // CONNECTING synchronously, so no thread timing here.
            assertTrue(provider.authState is ChatDeviceAuth.State.Authorized)
            assertEquals(
                ChatConnectionState.CONNECTING,
                ChatBus.current.providers[ChatProviderId.YOUTUBE]?.state
            )
        } finally {
            mgr.stopAll()
            ChatBus.reset()
        }
    }

    @Test
    fun grantWhileDisabledRecordsButNeverStarts() {
        ChatBus.reset()
        val provider = YouTubeChatProvider(FakeTransport(), FakeSupplier())
        val mgr = manager(provider, enabled = false)
        try {
            mgr.interactiveGrant(ChatProviderId.YOUTUBE, "tok1")
            // Fresh consent is authoritative (recorded), but a
            // disabled provider stays stopped until the user enables.
            assertTrue(provider.authState is ChatDeviceAuth.State.Authorized)
            assertNull(ChatBus.current.providers[ChatProviderId.YOUTUBE])
        } finally {
            mgr.stopAll()
            ChatBus.reset()
        }
    }

    @Test
    fun deniedAndFailedRouteToTheProvider() {
        ChatBus.reset()
        val provider = YouTubeChatProvider(FakeTransport(), FakeSupplier())
        val mgr = manager(provider, enabled = true)
        try {
            mgr.startAll()
            provider.beginLink()
            mgr.interactiveDenied(ChatProviderId.YOUTUBE, "Sign-in was cancelled.")
            val denied = provider.authState as ChatDeviceAuth.State.Denied
            assertEquals("Sign-in was cancelled.", denied.reason)
            provider.beginLink()
            mgr.interactiveFailed(ChatProviderId.YOUTUBE, "noisy")
            val failed = provider.authState as ChatDeviceAuth.State.Failed
            assertEquals("noisy", failed.reason)
        } finally {
            mgr.stopAll()
            ChatBus.reset()
        }
    }
}
