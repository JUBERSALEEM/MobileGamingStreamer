package com.jubersaleem.mobilegamingstreamer.chat

/**
 * Layer-2 incoming-chat cards policy (pure JVM, no Android): which
 * arriving messages become translucent overlay cards, how many stay
 * on screen, and when each auto-dismisses. The overlay controller
 * owns Views/timers/positioning; this owns the queue math, pinned
 * on the JVM.
 *
 * Cards are glances, not the chat log: newest arrivals surface
 * (bounded), each lives [CARD_LIFETIME_MS], the screen never holds
 * more than [MAX_VISIBLE], and anything past [MAX_QUEUED] memory
 * drops oldest-first. The full log stays in the Stream Controls
 * panel and the app's chat surfaces.
 */
object ChatCardPolicy {
    /** Cards on screen at once (newest last; oldest pushed out, never paged). */
    const val MAX_VISIBLE = 3

    /** Arrivals remembered past the screen (oldest drops past this bound). */
    const val MAX_QUEUED = 8

    /** One card's on-screen life before it auto-dismisses. */
    const val CARD_LIFETIME_MS = 8_000L

    /** Author/text caps (cards glance; the panel holds the log). */
    const val MAX_AUTHOR_CHARS = 24
    const val MAX_TEXT_CHARS = 120

    /** One card: normalized arrival + its show timestamp (wall ms). */
    data class Card(
        /** Provider-scoped dedupe key (`PROVIDER:messageId`). */
        val key: String,
        /** Short provider tag (`YT` / `TW`). */
        val tag: String,
        val author: String,
        val text: String,
        val shownAtMs: Long
    )

    /**
     * Normalize one arrival into a card (null when there is nothing
     * to show — blank text never becomes a card).
     */
    fun cardFor(
        provider: ChatProviderId,
        id: String,
        author: String,
        text: String,
        nowMs: Long
    ): Card? {
        val cleanText = text.trim().take(MAX_TEXT_CHARS)
        if (cleanText.isEmpty()) return null
        val cleanAuthor = author.trim().take(MAX_AUTHOR_CHARS).ifBlank { "Unknown" }
        val tag = if (provider == ChatProviderId.YOUTUBE) "YT" else "TW"
        return Card(
            key = provider.name + ":" + id,
            tag = tag,
            author = cleanAuthor,
            text = cleanText,
            shownAtMs = nowMs
        )
    }

    /**
     * Append one card: deduped by key (a re-push refreshes place,
     * never duplicates), bounded to the visible window plus the
     * queue memory, oldest drops first.
     */
    fun push(cards: List<Card>, card: Card): List<Card> {
        val merged = cards.filterNot { it.key == card.key } + card
        return merged.takeLast(MAX_VISIBLE + MAX_QUEUED)
    }

    /**
     * Drop expired cards (shown for [CARD_LIFETIME_MS] or more).
     * Boundary-exact: a card exactly at its lifetime is gone.
     */
    fun prune(cards: List<Card>, nowMs: Long): List<Card> {
        return cards.filter { nowMs - it.shownAtMs < CARD_LIFETIME_MS }
    }

    /** The on-screen window (newest last). */
    fun visible(cards: List<Card>): List<Card> = cards.takeLast(MAX_VISIBLE)
}
