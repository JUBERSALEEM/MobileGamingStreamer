package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L1 chat core: backoff math, quota ledger, rate limiter, device-auth
 * machine, bus rings, and text sanitation. Every provider behavior in
 * L2/L3 stands on these contracts.
 */
class ChatCoreTest {

    @Test
    fun backoffDoublesAndCaps() {
        assertEquals(2_000L, ChatBackoff.delayFor(1))
        assertEquals(4_000L, ChatBackoff.delayFor(2))
        assertEquals(8_000L, ChatBackoff.delayFor(3))
        assertEquals(60_000L, ChatBackoff.delayFor(10))
        assertEquals(60_000L, ChatBackoff.delayFor(100))
        assertEquals(2_000L, ChatBackoff.delayFor(0))
        assertEquals(2_000L, ChatBackoff.delayFor(-4))
    }

    @Test
    fun idleResolveCadenceIsSlowAndDistinctFromReconnectLadder() {
        // The idle cadence must be far slower than the reconnect cap —
        // each idle retry is a billable liveBroadcasts.list (1 unit).
        assertTrue(ChatBackoff.IDLE_RESOLVE_DELAY_MS >= 10 * ChatBackoff.MAX_DELAY_MS)
        assertEquals(600_000L, ChatBackoff.IDLE_RESOLVE_DELAY_MS)
    }

    @Test
    fun quotaLedgerGuardsAndRollsPacificDays() {
        var ledger = ChatQuotaLedger()
        val t0 = 1_800_000_000_000L
        ledger = ledger.trySpend(t0, 5, 10)!!
        assertEquals(5, ledger.spentAt(t0))
        assertNull("overspend must be denied", ledger.trySpend(t0, 6, 10))
        // A new PACIFIC day resets the spend (Google's reset boundary,
        // DST-safe: walk forward until the day key changes).
        var t1 = t0 + 3_600_000L
        while (ChatQuotaLedger.dayKey(t1) == ChatQuotaLedger.dayKey(t0)) {
            t1 += 3_600_000L
        }
        assertEquals(0, ledger.spentAt(t1))
        ledger = ledger.trySpend(t1, 10, 10)!!
        assertEquals(10, ledger.spentAt(t1))
        assertNull(ledger.trySpend(t1, 1, 10))
    }

    @Test
    fun rateLimiterBucketsAndSpaces() {
        var limiter = ChatRateLimiter.twitch()
        // Sustained max-rate sends drain the bucket eventually (the
        // 1.1s spacing refills ~0.66 tokens per send, so the 18-token
        // burst absorbs far more than 18 sends before denying).
        var now = 1_000_000L
        var granted = 0
        repeat(200) {
            val next = limiter.tryTake(now) ?: return@repeat
            limiter = next
            granted += 1
            now += 1_100L
        }
        assertTrue("bucket absorbed the burst: $granted", granted > 18)
        assertNull("bucket finally spent", limiter.tryTake(now))
        // Spacing gate: a fresh bucket still refuses a too-soon send.
        var spaced = ChatRateLimiter.twitch().tryTake(5_000L)!!
        assertNull(spaced.tryTake(5_000L + 1_099L))
        spaced = spaced.tryTake(5_000L + 1_100L)!!
        assertEquals(16.66, spaced.tokens, 0.01)
        // Refill over time (30s restores the bucket).
        val rested = spaced.tryTake(5_000L + 1_100L + 30_000L)!!
        assertTrue(rested.tokens > 16.0)
    }

    @Test
    fun deviceAuthHappyPath() {
        val code = ChatDeviceAuth.IssuedCode(
            deviceCode = "d", userCode = "U", verificationUri = "https://x",
            expiresAtMs = 99L, pollIntervalMs = 5_000L
        )
        var state: ChatDeviceAuth.State = ChatDeviceAuth.State.Idle
        state = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.CodeReceived(code))
        assertTrue(state is ChatDeviceAuth.State.CodeIssued)
        state = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.PollPending)
        assertTrue(state is ChatDeviceAuth.State.CodeIssued)
        state = ChatDeviceAuth.next(
            state, ChatDeviceAuth.Event.PollSlowDown(5_000L)
        ) as ChatDeviceAuth.State.CodeIssued
        assertEquals(10_000L, state.code.pollIntervalMs)
        // A grant without tokens never authorizes.
        state = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.PollGranted, null)
        assertTrue(state is ChatDeviceAuth.State.CodeIssued)
        state = ChatDeviceAuth.next(
            state, ChatDeviceAuth.Event.PollGranted,
            ChatDeviceAuth.Tokens("a", "r", 1_000_000L)
        )
        assertTrue(state is ChatDeviceAuth.State.Authorized)
        // Authorized is sticky (refresh is a new flow).
        state = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.CodeLapsed)
        assertTrue(state is ChatDeviceAuth.State.Authorized)
        state = ChatDeviceAuth.next(state, ChatDeviceAuth.Event.Reset)
        assertTrue(state is ChatDeviceAuth.State.Idle)
    }

    @Test
    fun deviceAuthTerminalPaths() {
        val code = ChatDeviceAuth.IssuedCode(
            deviceCode = "d", userCode = "U", verificationUri = "https://x",
            expiresAtMs = 99L, pollIntervalMs = 5_000L
        )
        var denied: ChatDeviceAuth.State = ChatDeviceAuth.State.CodeIssued(code)
        denied = ChatDeviceAuth.next(denied, ChatDeviceAuth.Event.PollDenied("no"))
        assertTrue(denied is ChatDeviceAuth.State.Denied)
        // Terminal states ignore everything but Reset.
        denied = ChatDeviceAuth.next(denied, ChatDeviceAuth.Event.PollGranted)
        assertTrue(denied is ChatDeviceAuth.State.Denied)
        var expired: ChatDeviceAuth.State = ChatDeviceAuth.State.CodeIssued(code)
        expired = ChatDeviceAuth.next(expired, ChatDeviceAuth.Event.CodeLapsed)
        assertTrue(expired is ChatDeviceAuth.State.Expired)
        var failed: ChatDeviceAuth.State = ChatDeviceAuth.State.CodeIssued(code)
        failed = ChatDeviceAuth.next(failed, ChatDeviceAuth.Event.TransportFailed("blip"))
        assertTrue("transport blips stay in flow", failed is ChatDeviceAuth.State.CodeIssued)
        failed = ChatDeviceAuth.next(failed, ChatDeviceAuth.Event.GiveUp("budget spent"))
        assertTrue(failed is ChatDeviceAuth.State.Failed)
    }

    @Test
    fun tokenRefreshSkewsEarly() {
        val tokens = ChatDeviceAuth.Tokens("a", "r", 1_000_000L)
        assertFalse(ChatDeviceAuth.needsRefresh(tokens, 939_999L))
        assertTrue(ChatDeviceAuth.needsRefresh(tokens, 940_000L))
        assertFalse(ChatDeviceAuth.needsRefresh(tokens.copy(accessExpiresAtMs = 0L), 9_999_999L))
    }

    @Test
    fun busRingsDedupeAndBound() {
        ChatBus.reset()
        val first = ChatMessage("m1", ChatProviderId.YOUTUBE, "ann", "hi", 1L)
        ChatBus.postMessage(first)
        ChatBus.postMessage(first.copy(text = "hi again"))
        val messages = ChatBus.current.messages
        assertEquals(1, messages.size)
        assertEquals("hi again", messages.first().text)
        // Same id on another provider is a different message.
        ChatBus.postMessage(first.copy(provider = ChatProviderId.TWITCH))
        assertEquals(2, ChatBus.current.messages.size)
        // The ring bounds itself.
        repeat(ChatModelLimits.MAX_MESSAGES_PER_PROVIDER * 3) { n ->
            ChatBus.postMessage(
                ChatMessage("f$n", ChatProviderId.YOUTUBE, "a", "t", 10L + n)
            )
        }
        assertEquals(
            ChatModelLimits.MAX_MESSAGES_PER_PROVIDER * ChatProviderId.values().size,
            ChatBus.current.messages.size
        )
        ChatBus.postState(ChatProviderId.TWITCH, ChatConnectionState.LIVE)
        assertEquals(
            ChatConnectionState.LIVE,
            ChatBus.current.providers[ChatProviderId.TWITCH]!!.state
        )
        ChatBus.postNote(ChatProviderId.YOUTUBE, "quota", "42")
        assertEquals("42", ChatBus.current.notes["YOUTUBE:quota"])
        ChatBus.reset()
        assertTrue(ChatBus.current.messages.isEmpty())
    }

    @Test
    fun textSanitizedToWire() {
        assertEquals("hi", ChatModelLimits.sanitizeText("  hi  "))
        assertEquals("a b", ChatModelLimits.sanitizeText("a\nb"))
        assertEquals("a b", ChatModelLimits.sanitizeText("a\rb"))
        assertEquals("x".repeat(200), ChatModelLimits.sanitizeText("x".repeat(900), 200))
        assertEquals("", ChatModelLimits.sanitizeText("   "))
    }
}
