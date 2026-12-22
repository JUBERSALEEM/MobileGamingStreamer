package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 local quota ledger (YouTube Data API unit estimates). Pure logic
 * with a deterministic day key: the provider reserves before transport
 * I/O and keeps failed or ambiguous attempts charged conservatively, so
 * it never knowingly sends without a persisted local reservation. A day
 * rollover resets the local estimate. Time is a parameter for deterministic tests.
 *
 * Day boundary: Google resets the default per-project pool at midnight
 * PACIFIC (America/Los_Angeles, DST-aware), so the day key is the
 * Pacific calendar date (epoch day) of the spend — exact, including
 * 23/25-hour DST days. Ledgers persisted by older builds hold a UTC
 * bucket instead; on first touch they read as a different (older) day
 * and reset to zero — a one-time conservative reset, never an
 * overspend.
 *
 * The ledger is a guardrail, not the authority: the provider treats a
 * `quotaExceeded` answer as terminal-for-the-day (ERROR state + honest
 * reason) no matter what the ledger allows. The API error is always
 * the truth about the real pool.
 */
data class ChatQuotaLedger(
    /** Pacific-epoch-day key this spend belongs to ([dayKey] of the first spend). */
    val dayBucket: Long = -1L,
    val spentUnits: Int = 0
) {
    /** Spend [cost] at [wallMs] against [dayCap]: granted → new ledger, else null. */
    fun trySpend(wallMs: Long, cost: Int, dayCap: Int): ChatQuotaLedger? {
        if (cost <= 0 || dayCap <= 0 || spentUnits < 0) return null
        val bucket = dayKey(wallMs)
        val spent = if (bucket != dayBucket) 0 else spentUnits
        if (spent.toLong() + cost.toLong() > dayCap.toLong()) return null
        return copy(dayBucket = bucket, spentUnits = spent + cost)
    }

    fun spentAt(wallMs: Long): Int =
        if (dayKey(wallMs) != dayBucket) 0 else spentUnits

    /** Persisted form (`dayBucket:spentUnits`). Garbage decodes to null. */
    fun encode(): String = "$dayBucket:$spentUnits"

    companion object {
        /**
         * Pacific calendar date of [wallMs] as an epoch-day key — the
         * same boundary Google uses for the daily quota reset.
         */
        fun dayKey(wallMs: Long): Long =
            java.time.Instant.ofEpochMilli(wallMs)
                .atZone(java.time.ZoneId.of("America/Los_Angeles"))
                .toLocalDate().toEpochDay()

        fun decode(raw: String?): ChatQuotaLedger? {
            try {
                if (raw.isNullOrBlank()) return null
                val parts = raw.trim().split(':')
                if (parts.size != 2) return null
                val bucket = parts[0].toLongOrNull() ?: return null
                val spent = parts[1].toIntOrNull() ?: return null
                if (spent < 0) return null
                return ChatQuotaLedger(bucket, spent)
            } catch (_: Exception) {
                return null
            }
        }
    }
}
