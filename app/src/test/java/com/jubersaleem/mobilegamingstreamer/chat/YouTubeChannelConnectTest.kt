package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Sign-in works but the account never connects" regressions for
 * the YouTube chat provider:
 *
 * - a Google account with NO YouTube channel answers every call
 *   with `youtubeSignupRequired` — it must read as a no-channel
 *   state (with the exact fix), never as a re-link prompt, and must
 *   not hot-loop;
 * - a permanent 4xx (e.g. disabled API) must halt with the reason
 *   instead of spinning RECONNECTING forever;
 * - the raw API reason must stay visible in the status line;
 * - unlink must WAKE the worker (a stale CONNECTING must not
 *   survive a disconnect);
 * - a halted worker revives through the ordinary start path;
 * - disconnect must revoke the grant (not just drop the cache),
 *   or the next silent authorize reconnects the account.
 */
class YouTubeChannelConnectTest {
    private class FakeTransport(
        var handler: (String, String) -> HttpTransport.Result? = { _, _ -> null }
    ) : HttpTransport {
        val calls = mutableListOf<String>()
        override fun wallMs(): Long = System.currentTimeMillis()
        override fun get(url: String, headers: Map<String, String>): HttpTransport.Result? {
            calls += "GET $url"
            return handler("GET", url)
        }

        override fun postForm(url: String, fields: Map<String, String>): HttpTransport.Result? =
            handler("POST", url)

        override fun postJson(
            url: String,
            headers: Map<String, String>,
            body: String
        ): HttpTransport.Result? = handler("POST", url)
    }

    private class FakeSupplier(
        var fallback: SilentAuth = SilentAuth.Granted("tok")
    ) : YouTubeTokenSupplier {
        @Volatile var revokes = 0
        @Volatile var silentCalls = 0
        var remembered = mutableListOf<String>()
        override fun authorizeSilently(): SilentAuth {
            silentCalls++
            return fallback
        }
        override fun dropCached(accessToken: String) { }
        override fun rememberToken(accessToken: String) {
            remembered += accessToken
        }

        override fun revokeGrant() {
            revokes++
        }
    }

    private class FakeHost : ChatSessionHost {
        val events = LinkedBlockingQueue<Pair<ChatConnectionState, String?>>()
        val notes = LinkedBlockingQueue<Pair<String, String>>()
        override fun postMessage(message: ChatMessage) { }
        override fun postSend(send: ChatSend) { }
        override fun postState(
            provider: ChatProviderId,
            state: ChatConnectionState,
            reason: String?
        ) {
            events += state to reason
        }

        override fun postNote(provider: ChatProviderId, key: String, value: String) {
            notes += key to value
        }

        override fun elapsedMs(): Long = System.currentTimeMillis()
        override fun wallMs(): Long = System.currentTimeMillis()
    }

    private fun result(code: Int, body: String) = HttpTransport.Result(code, body)

    private fun signupRequired() = result(
        401,
        "{\"error\":{\"code\":401,\"errors\":[{\"reason\":\"youtubeSignupRequired\"," +
            "\"domain\":\"youtube.header\"}],\"message\":\"Unauthorized\"}}"
    )

    private fun channelNotFound() = result(
        404,
        "{\"error\":{\"code\":404,\"errors\":[{\"reason\":\"channelNotFound\"}]," +
            "\"message\":\"Channel not found\"}}"
    )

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

    @Test
    fun noChannelIsItsOwnErrorReason() {
        // Callers test isChannelMissing() BEFORE isAuth(), and a
        // 401 youtubeSignupRequired is still an HTTP 401 — the
        // ordering plus this classifier is what keeps a channel-less
        // account from being told to "re-link".
        val signup = YouTubeChatApi.parseApiError(
            "{\"error\":{\"errors\":[{\"reason\":\"youtubeSignupRequired\"}]}}", 401
        )
        assertTrue(signup.isChannelMissing())
        assertTrue(signup.isAuth())
        // channels.list answers 404 channelNotFound: never an
        // authentication failure.
        val missing = YouTubeChatApi.parseApiError(
            "{\"error\":{\"errors\":[{\"reason\":\"channelNotFound\"}]}}", 404
        )
        assertTrue(missing.isChannelMissing())
        assertFalse("channelNotFound must never surface as a re-link", missing.isAuth())
        // An ordinary bad token is NOT mistaken for the no-channel case.
        val expired = YouTubeChatApi.parseApiError(
            "{\"error\":{\"errors\":[{\"reason\":\"authError\"}]}}", 401
        )
        assertTrue(expired.isAuth())
        assertFalse(expired.isChannelMissing())
    }

    @Test
    fun signupRequiredHaltsWithTheRealReasonInsteadOfRelinking() {
        val transport = FakeTransport { _, url ->
            when {
                url.contains("channels?") -> signupRequired()
                url.contains("liveBroadcasts") -> signupRequired()
                // Any chat poll would be a hot loop: record it.
                else -> signupRequired()
            }
        }
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier(), linkTimeoutMs = -1L)
        provider.start(host)
        try {
            val terminal = awaitState(host, ChatConnectionState.ERROR, ChatConnectionState.LIVE)
            assertEquals(ChatConnectionState.ERROR, terminal.first)
            val reason = terminal.second ?: ""
            // The exact API reason stays visible and no re-link is
            // demanded (relinking the same account changes nothing).
            assertTrue("raw reason must stay visible: $reason", reason.contains("youtubeSignupRequired"))
            assertFalse("must not ask for a re-link: $reason", reason.contains("relink", true))
            // The worker halted: no further states arrive.
            assertEquals(null, host.events.poll(700, TimeUnit.MILLISECONDS))
        } finally {
            provider.stop()
        }
    }

    @Test
    fun noChannelIsRecordedOnTheBusForTheAccountSurfaces() {
        val transport = FakeTransport { _, url ->
            if (url.contains("channels?")) {
                result(200, "{\"items\":[]}")
            } else {
                result(200, "{\"items\":[]}")
            }
        }
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier(), linkTimeoutMs = -1L)
        provider.start(host)
        try {
            var seen = false
            val deadline = System.currentTimeMillis() + 5_000L
            while (System.currentTimeMillis() < deadline && !seen) {
                val note = host.notes.poll(500, TimeUnit.MILLISECONDS) ?: continue
                if (note.first == "channel_missing" && note.second == "1") seen = true
            }
            assertTrue("an empty channels.list must be recorded as no-channel", seen)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun disabledApiHaltsInsteadOfSpinningReconnecting() {
        val transport = FakeTransport { _, _ ->
            result(
                403,
                "{\"error\":{\"code\":403,\"errors\":[{\"reason\":\"accessNotConfigured\"}]," +
                    "\"message\":\"Access Not Configured\"}}"
            )
        }
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier(), linkTimeoutMs = -1L)
        provider.start(host)
        try {
            val terminal = awaitState(host, ChatConnectionState.ERROR)
            assertTrue(
                "the setup reason must be named: ${terminal.second}",
                (terminal.second ?: "").contains("accessNotConfigured")
            )
            // A permanent 4xx must not keep the loop alive.
            assertEquals(null, host.events.poll(700, TimeUnit.MILLISECONDS))
        } finally {
            provider.stop()
        }
    }

    @Test
    fun apiLineAlwaysCarriesTheMachineReason() {
        // The old line dropped the reason whenever the human message
        // repeated or contradicted it; the exact reason is what makes
        // "not connecting" diagnosable from the phone.
        val transport = FakeTransport { _, _ ->
            result(
                403,
                "{\"error\":{\"code\":403,\"errors\":[{\"reason\":\"insufficientPermissions\"}]," +
                    "\"message\":\"Insufficient Permission\"}}"
            )
        }
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier(), linkTimeoutMs = -1L)
        provider.start(host)
        try {
            val line = awaitState(host, ChatConnectionState.RECONNECTING, ChatConnectionState.ERROR)
                .second ?: ""
            assertTrue("line must carry the reason: $line", line.contains("insufficientPermissions"))
        } finally {
            provider.stop()
        }
    }

    @Test
    fun unlinkWakesTheWorkerAndDisconnectRevokes() {
        // Same handler shape the auth-flow tests use, so the worker
        // actually goes LIVE before the disconnect.
        val transport = FakeTransport { _, url ->
            when {
                url.contains("channels?") ->
                    result(200, "{\"items\":[{\"snippet\":{\"title\":\"G\"}}]}")
                url.contains("liveBroadcasts") ->
                    result(200, "{\"items\":[{\"snippet\":{\"liveChatId\":\"chat9\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                url.contains("liveChat") ->
                    result(200, "{\"pollingIntervalMillis\":60000,\"items\":[]}")
                else -> result(404, "{}")
            }
        }
        val supplier = FakeSupplier()
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, supplier, linkTimeoutMs = -1L)
        provider.start(host)
        try {
            awaitState(host, ChatConnectionState.LIVE)
            // The live loop now polls at the server interval (60s in
            // this handler), so a fresh post-unlink state can only
            // arrive because unlink() WOKE it (the old unlink never
            // interrupted; a stale LIVE survived until an unrelated
            // tick). One wake lands on whichever sleep is active.
            provider.unlink()
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
            val after = awaitState(
                host, ChatConnectionState.CONNECTING, ChatConnectionState.ERROR
            )
            if (after.first == ChatConnectionState.ERROR) {
                assertTrue(
                    "post-unlink guidance must not demand a re-link: ${after.second}",
                    after.second?.contains("Link your YouTube account") == true
                )
            }
            // Revoke runs off-thread and must actually happen.
            val deadline = System.currentTimeMillis() + 2_000L
            while (System.currentTimeMillis() < deadline && supplier.revokes == 0) {
                Thread.sleep(50L)
            }
            assertEquals("disconnect must revoke the grant", 1, supplier.revokes)
        } finally {
            provider.stop()
        }
    }

    @Test
    fun unlinkRevokesBeforeDroppingTheCache() {
        // Ordering is load-bearing: the supplier's revoke reads the
        // remembered token, and dropCached() clears that slot. A
        // drop-first disconnect revoked nothing and the next silent
        // authorize() reconnected the account.
        val source = java.io.File(
            "app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt"
        ).takeIf { it.isFile }
            ?: java.io.File(
                "src/main/java/com/jubersaleem/mobilegamingstreamer/chat/YouTubeChatProvider.kt"
            )
        val text = source.readText()
        val start = text.indexOf("\"mgs-yt-unlink\"")
        val blockStart = text.lastIndexOf("Thread({", start)
        val block = text.substring(blockStart, start)
        val revokeAt = block.indexOf("tokens.revokeGrant(stale)")
        val dropAt = block.indexOf("tokens.dropCached(")
        assertTrue("unlink must revoke the token captured before a possible relink", revokeAt >= 0)
        assertTrue("unlink must still drop the cache", dropAt >= 0)
        assertTrue("revoke must run BEFORE the cache drop", revokeAt < dropAt)
    }

    @Test
    fun disconnectSuppressesSilentRegrantUntilTheUserLinksAgain() {
        val supplier = FakeSupplier()
        val host = FakeHost()
        val provider = YouTubeChatProvider(FakeTransport(), supplier, linkTimeoutMs = -1L)
        provider.start(host)
        try {
            awaitState(host, ChatConnectionState.CONNECTING, ChatConnectionState.ERROR)
            provider.onInteractiveGrant("live-token")
            awaitState(host, ChatConnectionState.CONNECTING, ChatConnectionState.RECONNECTING,
                ChatConnectionState.LIVE, ChatConnectionState.ERROR)
            // Cold start may legitimately authorize before the interactive
            // grant. Measure calls AFTER unlink, not a racy lifetime total.
            val silentBeforeDisconnect = supplier.silentCalls
            provider.unlink()
            assertTrue(provider.authState is ChatDeviceAuth.State.Idle)
            // A stopped/idle worker must not silently re-mint the
            // grant the user just removed.
            assertEquals(
                "no silent re-authorize after an explicit disconnect",
                silentBeforeDisconnect,
                supplier.silentCalls
            )
            // Linking again takes the interactive path: an armed
            // link waits for the sign-in UI and must NOT silently
            // authorize behind the user's back.
            provider.beginLink()
            val parked = awaitState(
                host, ChatConnectionState.CONNECTING, ChatConnectionState.ERROR
            )
            assertTrue(
                "an armed link must never silently authorize: ${parked.first}/${parked.second}",
                parked.second?.contains("Link your YouTube account") == true ||
                    parked.second?.contains("Waiting for Google sign-in") == true
            )
            val silentBefore = supplier.silentCalls
            // Completing it reconnects for real.
            provider.onInteractiveGrant("second-token")
            val live = awaitState(host, ChatConnectionState.LIVE, ChatConnectionState.RECONNECTING,
                ChatConnectionState.ERROR)
            assertTrue(
                "a fresh grant must not be mistaken for the disconnect: ${live.second}",
                live.second?.contains("Link your YouTube account") != true
            )
            assertTrue(
                "the armed link stayed interactive (no silent re-grant)",
                supplier.silentCalls == silentBefore
            )
        } finally {
            provider.stop()
        }
    }

    @Test
    fun interactiveGrantIsTrackedForRevocation() {
        val supplier = FakeSupplier()
        val provider = YouTubeChatProvider(FakeTransport(), supplier)
        provider.onInteractiveGrant("tok-remember-me")
        assertTrue(supplier.remembered.contains("tok-remember-me"))
    }

    @Test
    fun haltedWorkerRevivesThroughStart() {
        // AtomicBoolean: the worker thread must observe the flip.
        val fail = java.util.concurrent.atomic.AtomicBoolean(true)
        val transport = FakeTransport { _, url ->
            when {
                url.contains("channels?") ->
                    result(200, "{\"items\":[{\"snippet\":{\"title\":\"G\"}}]}")
                fail.get() -> result(
                    403,
                    "{\"error\":{\"errors\":[{\"reason\":\"accessNotConfigured\"}]}}"
                )
                url.contains("liveBroadcasts") ->
                    result(200, "{\"items\":[{\"snippet\":{\"liveChatId\":\"chat1\"},\"status\":{\"lifeCycleStatus\":\"live\"}}]}")
                url.startsWith("https://www.googleapis.com/youtube/v3/liveChat/messages?") ->
                    result(200, "{\"pollingIntervalMillis\":60000,\"items\":[]}")
                url.contains("/youtube/v3/liveChatMessages") ->
                    result(599, "legacy route must not be used")
                else -> result(404, "{}")
            }
        }
        val host = FakeHost()
        val provider = YouTubeChatProvider(transport, FakeSupplier(), linkTimeoutMs = -1L)
        provider.start(host)
        try {
            // Drain until the HALT itself lands (an earlier ERROR can
            // be the pre-grant park), then prove the loop went quiet.
            while (true) {
                val event = awaitState(host, ChatConnectionState.ERROR)
                if ((event.second ?: "").contains("accessNotConfigured")) break
            }
            assertEquals(null, host.events.poll(600, TimeUnit.MILLISECONDS))
            fail.set(false)
            // The surfaces call startAll() periodically; that must heal
            // a halted worker once the cause is gone.
            provider.start(host)
            val revived = awaitState(host, ChatConnectionState.LIVE)
            assertEquals(ChatConnectionState.LIVE, revived.first)
        } finally {
            provider.stop()
        }
    }
}
