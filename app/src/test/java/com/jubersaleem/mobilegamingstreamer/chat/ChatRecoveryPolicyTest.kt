package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.ChatRecoveryPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The message-list error decision, pinned without any network or Android. */
class ChatRecoveryPolicyTest {

    private fun err(code: Int, reason: String) = YouTubeChatApi.ApiError(code, reason, "m")

    @Test
    fun liveChatNotFoundIsReResolvedWhileRetriesRemain() {
        assertEquals(Action.RE_RESOLVE, ChatRecoveryPolicy.forMessagesError(err(404, "liveChatNotFound"), 0))
        assertEquals(
            Action.RE_RESOLVE,
            ChatRecoveryPolicy.forMessagesError(err(404, "liveChatNotFound"), ChatRecoveryPolicy.MAX_CHAT_NOT_FOUND_RETRIES - 1)
        )
    }

    @Test
    fun notFoundGivesUpOnceRetriesAreSpent() {
        assertEquals(
            Action.GIVE_UP_NOT_FOUND,
            ChatRecoveryPolicy.forMessagesError(err(404, "liveChatNotFound"), ChatRecoveryPolicy.MAX_CHAT_NOT_FOUND_RETRIES)
        )
    }

    /** A 404 without the chat-not-found reason is not proof the ID is wrong: terminal, not a loop. */
    @Test
    fun aBare404WithoutTheChatNotFoundReasonIsTerminalNotALoop() {
        assertEquals(Action.NOT_FOUND_UNEXPLAINED, ChatRecoveryPolicy.forMessagesError(err(404, "notFound"), 0))
        assertEquals(Action.NOT_FOUND_UNEXPLAINED, ChatRecoveryPolicy.forMessagesError(err(404, ""), 0))
        assertEquals(Action.NOT_FOUND_UNEXPLAINED, ChatRecoveryPolicy.forMessagesError(err(404, "unknown"), 0))
    }

    @Test
    fun endedAndDisabledChatsAreTerminalAtOnce() {
        assertEquals(Action.CHAT_ENDED, ChatRecoveryPolicy.forMessagesError(err(404, "liveChatEnded"), 0))
        assertEquals(Action.CHAT_DISABLED, ChatRecoveryPolicy.forMessagesError(err(403, "liveChatDisabled"), 0))
    }

    @Test
    fun quotaNeverTriggersAReResolve() {
        assertEquals(Action.QUOTA, ChatRecoveryPolicy.forMessagesError(err(403, "quotaExceeded"), 0))
        assertEquals(Action.QUOTA, ChatRecoveryPolicy.forMessagesError(err(403, "dailyLimitExceeded"), 0))
    }

    @Test
    fun authErrorsAreAuthNotNotFound() {
        assertEquals(Action.AUTH, ChatRecoveryPolicy.forMessagesError(err(401, "authError"), 0))
    }

    @Test
    fun transientErrorsBackOffAndPermanentRequestErrorsHalt() {
        assertEquals(Action.BACKOFF, ChatRecoveryPolicy.forMessagesError(err(500, "backendError"), 0))
        assertEquals(Action.BACKOFF, ChatRecoveryPolicy.forMessagesError(err(429, "rateLimitExceeded"), 0))
        assertEquals(Action.PERMANENT_API_ERROR, ChatRecoveryPolicy.forMessagesError(err(400, "invalidParameter"), 0))
        assertEquals(Action.PERMANENT_API_ERROR, ChatRecoveryPolicy.forMessagesError(err(403, "forbidden"), 0))
    }

    @Test
    fun reResolveDelayGrowsAndStaysCapped() {
        val first = ChatRecoveryPolicy.reResolveDelayMs(1)
        val second = ChatRecoveryPolicy.reResolveDelayMs(2)
        assertTrue(second > first)
        assertTrue(ChatRecoveryPolicy.reResolveDelayMs(50) <= ChatBackoff.MAX_DELAY_MS)
    }

    /** The worker must act on the policy, not on a hand-written permanent branch. */
    @Test
    fun theWorkerRoutesMessageErrorsThroughThePolicy() {
        val worker = mainSource("chat/YouTubeChatProvider.kt")
        assertTrue(worker.contains("ChatRecoveryPolicy.forMessagesError(page.error, notFoundRetries)"))
        assertTrue(worker.contains("ChatRecoveryPolicy.Action.RE_RESOLVE"))
    }

    // ---- intercepted paths (HTML 404 from a VPN/proxy) ---------------------

    /**
     * Device-reported: an HTML 404 page (a DOCTYPE body) where YouTube's
     * JSON error should be. The API never sends HTML — a VPN, proxy or
     * captive portal intercepted the call. It says NOTHING about the chat,
     * so it must retry with backoff and never halt the session.
     */
    @Test
    fun aGatewayInterceptionRetriesInsteadOfDying() {
        val gateway = YouTubeChatApi.parseApiError(
            "<!DOCTYPE html><html lang=\"en\"><meta charset=\"utf-8\">…404 page…", 404
        )
        assertTrue("the HTML body must be classified as a gateway interception", gateway.isGateway())
        assertEquals("reason must name the interception", "non_json_gateway", gateway.reason)
        assertTrue("the raw HTML must never reach the user", !gateway.message.contains("<"))
        assertTrue("an intercepted 404 must not read as a chat not-found", !gateway.isNotFound())
        assertEquals(
            "the worker must keep retrying (BACKOFF), never terminate",
            Action.BACKOFF,
            ChatRecoveryPolicy.forMessagesError(gateway, 0)
        )
    }

    @Test
    fun realJsonErrorsStillParseAsBefore() {
        val json = YouTubeChatApi.parseApiError(
            "{\"error\":{\"code\":404,\"message\":\"chat gone\",\"errors\":[{\"reason\":\"liveChatNotFound\"}]}}",
            404
        )
        assertEquals("liveChatNotFound", json.reason)
        assertTrue(json.isChatNotFound())
        assertEquals(Action.RE_RESOLVE, ChatRecoveryPolicy.forMessagesError(json, 0))
    }
}

/**
 * Read a main-source file, resolving the path from BOTH module layouts:
 * Gradle runs tests with cwd at app/, the JVM harness at the repo root.
 */
private fun mainSource(path: String): String {
    val candidates = listOf(
        java.io.File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
        java.io.File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
    )
    return candidates.firstOrNull { it.isFile }?.readText()
        ?: throw AssertionError("missing source: $path")
}
