package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 send rate limiter. Pure token bucket + minimum-spacing gate:
 * the bucket caps bursts (Twitch: 18 per 30s for a regular account —
 * under Twitch's 20 so a warning never fires), the spacing gate
 * enforces at least [minSpacingMs] between sends (Twitch: 1100ms).
 * Time is a parameter; tests drive it deterministically.
 */
data class ChatRateLimiter(
    val capacity: Int,
    val refillOnePerMs: Long,
    val minSpacingMs: Long,
    val tokens: Double = capacity.toDouble(),
    val lastRefillMs: Long = 0L,
    val lastSendMs: Long = Long.MIN_VALUE
) {
    /** Take one send slot at [nowMs]: granted → new limiter, else null. */
    fun tryTake(nowMs: Long): ChatRateLimiter? {
        if (capacity <= 0 || refillOnePerMs <= 0L) return null
        val elapsed = (nowMs - lastRefillMs).coerceAtLeast(0L)
        val refilled = (tokens + elapsed.toDouble() / refillOnePerMs.toDouble())
            .coerceAtMost(capacity.toDouble())
        if (refilled < 1.0) return null
        if (lastSendMs != Long.MIN_VALUE && nowMs - lastSendMs < minSpacingMs) return null
        return copy(tokens = refilled - 1.0, lastRefillMs = nowMs, lastSendMs = nowMs)
    }

    /** Twitch regular-account discipline (conservative under the documented 20/30s). */
    companion object {
        fun twitch(): ChatRateLimiter = ChatRateLimiter(
            capacity = 18,
            refillOnePerMs = 30_000L / 18,
            minSpacingMs = 1_100L
        )

        /**
         * YouTube send discipline. YouTube publishes no chat-send
         * rate, so this is quota protection (20 units per insert)
         * plus a flood guard — deliberately conservative, and never
         * presented as a YouTube-documented limit.
         */
        fun youtube(): ChatRateLimiter = ChatRateLimiter(
            capacity = 5,
            refillOnePerMs = 10_000L,
            minSpacingMs = 1_500L
        )
    }
}
