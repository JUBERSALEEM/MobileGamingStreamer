package com.jubersaleem.mobilegamingstreamer.chat

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch 2d structural pins: the chat session window — the service
 * binds it for exactly the session lifetime, the manager forwards
 * it to session-aware providers only, YouTube parks resolution
 * under a custom-only window (before any quota spend), and Twitch
 * stays mode-independent (self-resolving in every session shape).
 */
class ChatSessionStructureTest {
    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun serviceBindsTheWindowAfterValidation() {
        val service = src("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("ChatSessionMode.forSession("))
        assertTrue(service.contains("directLeg = !directBroadcastId.isNullOrBlank()"))
        // Every validated output feeds the assembly.
        assertTrue(service.contains("secondaryStreamUrl?.ifBlank { null }"))
        assertTrue(service.contains("pendingExtraUrls"))
        // Bound AFTER the invalid-output refusals (a refused start
        // binds nothing): the bind sits past the last INVALID_SETUP
        // return in startBroadcast.
        val start = service.substringAfter("fun startBroadcast(")
        val lastRefusal = start.lastIndexOf("BroadcastStatusMessages.INVALID_SETUP")
        val bind = start.indexOf("ChatSessionMode.forSession(")
        assertTrue("bind must follow validation", lastRefusal >= 0 && bind > lastRefusal)
    }

    @Test
    fun serviceClearsTheWindowOnEveryTeardown() {
        val service = src("capture/RtmpBroadcastService.kt")
        val clears = "bindChatSessionIfPresent\\(null\\)".toRegex().findAll(service).count()
        assertTrue("window must clear on stop AND destroy (found $clears)", clears == 2)
    }

    @Test
    fun holderAndManagerPlumbTheMode() {
        val holder = src("chat/ChatAndroidWiring.kt")
        assertTrue(holder.contains("fun bindChatSessionIfPresent(mode: ChatSessionMode?)"))
        val manager = src("chat/ChatSessionManager.kt")
        assertTrue(manager.contains("fun bindSessionMode(mode: ChatSessionMode?)"))
        assertTrue(manager.contains("(provider as? SessionAwareChatProvider)?.bindSessionMode(mode)"))
        assertTrue(manager.contains("interface SessionAwareChatProvider : ChatProvider"))
    }

    @Test
    fun youTubeParksBeforeAnyQuotaSpend() {
        val provider = src("chat/YouTubeChatProvider.kt")
        assertTrue(provider.contains(") : LinkableChatProvider, SessionAwareChatProvider {"))
        assertTrue(provider.contains("override fun bindSessionMode(mode: ChatSessionMode?)"))
        assertTrue(provider.contains("PARKED_NO_YOUTUBE_LEG"))
        // The gate precedes the resolve spend inside ensureLiveChatId.
        val resolve = provider.substringAfter("private fun ensureLiveChatId(")
            .substringBefore("private fun drainOutbox(")
        val gate = resolve.indexOf("mode.isCustomOnly")
        val spend = resolve.indexOf("COST_BROADCAST_LIST")
        assertTrue("park gate must precede the quota spend", gate >= 0 && spend > gate)
        // Stop preserves the mode (a revive mid-session re-parks):
        // the stop() body must not touch sessionMode.
        val stop = provider.substringAfter("override fun stop()")
            .substringBefore("override fun queueSend(")
        assertFalse("stop() must preserve the session mode", stop.contains("sessionMode"))
    }

    @Test
    fun twitchStaysModeIndependent() {
        val twitch = src("chat/TwitchChatProvider.kt")
        assertFalse(twitch.contains("SessionAwareChatProvider"))
        assertFalse(twitch.contains("ChatSessionMode"))
        assertFalse(twitch.contains("bindSessionMode"))
        assertFalse(twitch.contains("sessionMode"))
        // Self-resolving: identity comes from its own token
        // validation, in every session shape, with no session input.
        assertTrue(twitch.contains("ensureIdentity(host, tokens)"))
        assertTrue(twitch.contains("TwitchChatApi.validateToken("))
    }
}
