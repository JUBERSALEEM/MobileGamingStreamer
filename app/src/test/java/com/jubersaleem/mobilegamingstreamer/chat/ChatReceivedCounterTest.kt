package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Part D: the floating dashboard's MESSAGES figure must be a real count
 * of received messages.
 *
 * The trap this pins: [ChatBus] keeps a RING capped at
 * [ChatModelLimits.MAX_MESSAGES_PER_PROVIDER], so `messages.size` stops
 * climbing at the cap. Rendering that size would show a monitor frozen
 * at 100 for the rest of the stream.
 */
class ChatReceivedCounterTest {

    @Before
    fun setUp() {
        ChatBus.reset()
    }

    @After
    fun tearDown() {
        ChatBus.reset()
    }

    private fun message(id: String, provider: ChatProviderId = ChatProviderId.YOUTUBE) =
        ChatMessage(
            id = id,
            provider = provider,
            author = "Ann",
            text = "hi $id",
            wallMs = 1_000L
        )

    @Test
    fun theCounterMatchesReceivedMessages() {
        ChatBus.postMessage(message("a"))
        ChatBus.postMessage(message("b"))
        ChatBus.postMessage(message("c"))
        assertEquals(3L, ChatBus.current.totalReceived())
    }

    /**
     * The pill's MESSAGES figure must count THIS session only. The bus is
     * process-wide, so a second stream in the same process would otherwise
     * start from the previous total. History stays in the ring.
     */
    @Test
    fun aNewSessionCountsFromZeroButKeepsTheHistory() {
        ChatBus.postMessage(message("a"))
        ChatBus.postMessage(message("b"))
        ChatBus.resetSessionCounts()
        assertEquals(0L, ChatBus.current.totalReceived())
        assertEquals(2, ChatBus.current.messages.size)
        ChatBus.postMessage(message("c"))
        assertEquals(1L, ChatBus.current.totalReceived())
    }

    /** The service must actually call the session reset at start. */
    @Test
    fun theBroadcastServiceResetsTheCountAtSessionStart() {
        val service = mainSource("capture/RtmpBroadcastService.kt")
        assertTrue(service.contains("ChatBus.resetSessionCounts()"))
    }

    @Test
    fun theCounterKeepsClimbingPastTheRingCap() {
        val cap = ChatModelLimits.MAX_MESSAGES_PER_PROVIDER
        // Twice the ring capacity: the list must stop growing, the
        // counter must not.
        for (i in 1..(cap * 2)) {
            ChatBus.postMessage(message("m$i"))
        }
        assertEquals(
            "ring must stay bounded",
            cap * ChatProviderId.values().size,
            ChatBus.current.messages.size
        )
        assertEquals(
            "counter must not freeze at the ring cap",
            (cap * 2).toLong(),
            ChatBus.current.totalReceived()
        )
    }

    @Test
    fun aDuplicateDeliveryDoesNotInflateTheCounter() {
        // Poll overlap can re-deliver the same provider id; counting it
        // twice would overstate what was actually received.
        ChatBus.postMessage(message("same"))
        ChatBus.postMessage(message("same"))
        assertEquals(1L, ChatBus.current.totalReceived())
        assertEquals(1, ChatBus.current.messages.size)
    }

    @Test
    fun theSameIdOnAnotherProviderCountsSeparately() {
        // Ids are provider-scoped, so a Twitch "1" and a YouTube "1" are
        // different messages and both must count.
        ChatBus.postMessage(message("1", ChatProviderId.YOUTUBE))
        ChatBus.postMessage(message("1", ChatProviderId.TWITCH))
        assertEquals(2L, ChatBus.current.totalReceived())
        assertEquals(1L, ChatBus.current.receivedCounts[ChatProviderId.YOUTUBE])
        assertEquals(1L, ChatBus.current.receivedCounts[ChatProviderId.TWITCH])
    }

    @Test
    fun nothingReceivedReadsAsZeroNotMissing() {
        assertEquals(0L, ChatBus.current.totalReceived())
        assertTrue(ChatBus.current.receivedCounts.isEmpty())
    }

    @Test
    fun resetClearsTheCounterForANewSession() {
        ChatBus.postMessage(message("a"))
        ChatBus.reset()
        assertEquals(0L, ChatBus.current.totalReceived())
        assertEquals(0, ChatBus.current.messages.size)
    }

    @Test
    fun stateAndNotePostsNeverTouchTheCounter() {
        ChatBus.postMessage(message("a"))
        ChatBus.postState(ChatProviderId.YOUTUBE, ChatConnectionState.LIVE)
        ChatBus.postNote(ChatProviderId.YOUTUBE, "quota", "7")
        assertEquals(1L, ChatBus.current.totalReceived())
    }

    @Test
    fun duplicateAndRepeatedStateOrNotePostsPreserveSnapshotIdentity() {
        ChatBus.postState(ChatProviderId.YOUTUBE, ChatConnectionState.DISCONNECTED)
        val initial = ChatBus.current
        ChatBus.postState(ChatProviderId.YOUTUBE, ChatConnectionState.DISCONNECTED)
        assertTrue("redundant state must not allocate a snapshot", ChatBus.current === initial)
        ChatBus.postNote(ChatProviderId.YOUTUBE, "poll", "ok")
        val withNote = ChatBus.current
        ChatBus.postNote(ChatProviderId.YOUTUBE, "poll", "ok")
        assertTrue("redundant note must not allocate a snapshot", ChatBus.current === withNote)

        assertTrue(ChatBus.postMessage(message("new")))
        val withMessage = ChatBus.current
        assertFalse("duplicate delivery must report no new message", ChatBus.postMessage(message("new")))
        assertTrue("duplicate delivery must not invalidate UI fast path", ChatBus.current === withMessage)
        ChatBus.postState(ChatProviderId.YOUTUBE, ChatConnectionState.LIVE)
        val live = ChatBus.current
        ChatBus.postState(ChatProviderId.YOUTUBE, ChatConnectionState.LIVE)
        assertTrue("repeated LIVE must not allocate a snapshot", ChatBus.current === live)
        assertEquals(1L, ChatBus.current.totalReceived())
    }

    @Test
    fun clearingMessagesAtSessionEndKeepsProviderStatesAndNotes() {
        ChatBus.postState(ChatProviderId.YOUTUBE, ChatConnectionState.LIVE)
        ChatBus.postNote(ChatProviderId.YOUTUBE, "quota", "7")
        ChatBus.postMessage(message("a"))
        ChatBus.postMessage(message("b"))
        ChatBus.clearMessages()
        assertEquals(0L, ChatBus.current.totalReceived())
        assertTrue(ChatBus.current.messages.isEmpty())
        assertEquals(
            ChatConnectionState.LIVE,
            ChatBus.current.providers[ChatProviderId.YOUTUBE]!!.state
        )
        assertEquals("7", ChatBus.current.notes["YOUTUBE:quota"])
    }

    @Test
    fun sameIdWithChangedContentMovesToTheTailWithoutRecounting() {
        ChatBus.postMessage(message("a"))
        ChatBus.postMessage(message("b"))
        assertFalse(ChatBus.postMessage(message("a").copy(text = "edited")))
        assertEquals(
            listOf("b", "a"),
            ChatBus.current.messages.map { it.id }
        )
        assertEquals("edited", ChatBus.current.messages.last().text)
        assertEquals(2L, ChatBus.current.totalReceived())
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
