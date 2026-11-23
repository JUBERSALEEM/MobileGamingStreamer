package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layer-2 card queue math: normalization, bounds, expiry, window. */
class ChatCardPolicyTest {
    private fun card(key: String, at: Long = 1_000L): ChatCardPolicy.Card {
        return ChatCardPolicy.Card(key, "YT", "Ann", "hey $key", at)
    }

    @Test
    fun arrivalsNormalizeAndBlankTextNeverCards() {
        val card = ChatCardPolicy.cardFor(
            ChatProviderId.YOUTUBE, "m1",
            "  AnnWithAVeryLongDisplayNamePastTheCap ",
            "  hello chat  ",
            5_000L
        )!!
        assertEquals("YOUTUBE:m1", card.key)
        assertEquals("YT", card.tag)
        assertEquals("AnnWithAVeryLongDisplayN", card.author)
        assertEquals("hello chat", card.text)
        assertEquals(5_000L, card.shownAtMs)
        val twitch = ChatCardPolicy.cardFor(ChatProviderId.TWITCH, "t9", "", "yo", 5_000L)!!
        assertEquals("TW", twitch.tag)
        assertEquals("Unknown", twitch.author)
        assertNull(ChatCardPolicy.cardFor(ChatProviderId.YOUTUBE, "m2", "Ann", "   ", 5_000L))
        val long = ChatCardPolicy.cardFor(
            ChatProviderId.YOUTUBE, "m3", "Ann", "x".repeat(500), 5_000L
        )!!
        assertEquals(120, long.text.length)
    }

    @Test
    fun pushDedupesAndBoundsOldestFirst() {
        var cards = emptyList<ChatCardPolicy.Card>()
        for (i in 1..(ChatCardPolicy.MAX_VISIBLE + ChatCardPolicy.MAX_QUEUED + 4)) {
            cards = ChatCardPolicy.push(cards, card("k$i"))
        }
        assertEquals(ChatCardPolicy.MAX_VISIBLE + ChatCardPolicy.MAX_QUEUED, cards.size)
        // Oldest dropped: k1..k4 are gone, the window holds the tail.
        assertEquals("k5", cards.first().key)
        assertEquals("k15", cards.last().key)
        // A re-push refreshes place without duplicating.
        cards = ChatCardPolicy.push(cards, card("k5"))
        assertEquals(ChatCardPolicy.MAX_VISIBLE + ChatCardPolicy.MAX_QUEUED, cards.size)
        assertEquals("k5", cards.last().key)
        assertEquals(1, cards.count { it.key == "k5" })
    }

    @Test
    fun pruneExpiresAtTheLifetimeBoundary() {
        val cards = listOf(
            card("fresh", at = 10_000L),
            card("edge", at = 2_000L),
            card("stale", at = 1_999L)
        )
        val kept = ChatCardPolicy.prune(cards, 10_000L)
        assertEquals(listOf("fresh"), kept.map { it.key })
    }

    @Test
    fun visibleWindowShowsNewestLast() {
        var cards = emptyList<ChatCardPolicy.Card>()
        for (i in 1..5) cards = ChatCardPolicy.push(cards, card("k$i"))
        val shown = ChatCardPolicy.visible(cards)
        assertEquals(ChatCardPolicy.MAX_VISIBLE, shown.size)
        assertEquals(listOf("k3", "k4", "k5"), shown.map { it.key })
        assertTrue(ChatCardPolicy.visible(emptyList()).isEmpty())
    }
}
