package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMessageDeduplicatorTest {
    private fun message(chat: String, id: String) = ChatMessage(
        id = id, provider = ChatProviderId.YOUTUBE, author = "viewer", text = chat,
        wallMs = 1L
    )

    @Test
    fun filtersReplayWhilePreservingFirstSeenOrderAndSeparatingChats() {
        val deduper = ChatMessageDeduplicator(capacity = 8)
        val first = deduper.filter("chat-a", listOf(message("a", "1"), message("a", "2")))
        val replay = deduper.filter("chat-a", listOf(message("a", "2"), message("a", "1"), message("a", "3")))
        val otherChat = deduper.filter("chat-b", listOf(message("b", "1")))
        assertEquals(listOf("1", "2"), first.map { it.id })
        assertEquals(listOf("3"), replay.map { it.id })
        assertEquals(listOf("1"), otherChat.map { it.id })
        assertEquals(4, deduper.size())
    }

    @Test
    fun filterRemainsBoundedAndAnEvictedIdMayBeSeenAgain() {
        val deduper = ChatMessageDeduplicator(capacity = 2)
        deduper.filter("chat", listOf(message("m", "a"), message("m", "b"), message("m", "c")))
        assertEquals(2, deduper.size())
        assertTrue(deduper.filter("chat", listOf(message("m", "a"))).isNotEmpty())
        assertEquals(2, deduper.size())
    }
}
