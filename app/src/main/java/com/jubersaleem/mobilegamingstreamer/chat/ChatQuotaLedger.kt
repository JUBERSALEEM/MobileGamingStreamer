package com.jubersaleem.mobilegamingstreamer.chat

/**
 * L1 quota ledger (YouTube Data API units). Pure: the provider asks
 * before spending, records after success — overspend is impossible by
 * construction, and a day rollover resets the spend. Time is a
 * parameter (wall clock, midnight-PT day boundary approximated by
 * UTC-midnight buckets — documented below), so tests drive it
 * deterministically.
 *
 * Day-boundary note: Google resets at midnight Pacific; the ledger
 * buckets by UTC midnight instead. The worst case is a few hours of
 * conservative under-spend near the boundary — never an overspend
 * against Google's actual reset, because spend only ever resets
 * EARLY-or-equal relative to Pacific midnight… no: UTC midnight is
 * 7-8h BEFORE Pacific midnight, so the ledger may reset early and
 * allow spend Google still counts against yesterday. Mitigation: the
 * provider treats quotaExceeded as terminal-for-the-day regardless of
 * the ledger (ERROR state + reason), so the ledger is a guardrail,
 * not the authority. The authority is always the API error.
 */
data class ChatQuotaLedger(
    /** UTC-midnight bucket this spend belongs to (wallMs / DAY). */
    val dayBucket: Long = -1L,
    val spentUnits: Int = 0
) {
    /** Spend [cost] at [wallMs] against [dayCap]: granted → new ledger, else null. */
    fun trySpend(wallMs: Long, cost: Int, dayCap: Int): ChatQuotaLedger? {
        if (cost <= 0 || dayCap <= 0) return null
        val bucket = wallMs / DAY_MS
        val spent = if (bucket != dayBucket) 0 else spentUnits
        if (spent + cost > dayCap) return null
        return copy(dayBucket = bucket, spentUnits = spent + cost)
    }

    fun spentAt(wallMs: Long): Int =
        if (wallMs / DAY_MS != dayBucket) 0 else spentUnits

    /** Persisted form (`dayBucket:spentUnits`). Garbage decodes to null. */
    fun encode(): String = "$dayBucket:$spentUnits"

    companion object {
        const val DAY_MS = 86_400_000L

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
