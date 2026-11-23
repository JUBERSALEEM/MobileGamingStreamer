package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger

/**
 * N3 YouTube Direct quota guardrail (pure).
 *
 * The control plane (provision + transitions + stats polls) spends
 * from its own day-capped ledger, persisted by the callers
 * (activity provisions, service transitions/polls) under one shared
 * prefs slot. The cap is deliberately small: a session provisions
 * once (52–152 units), transitions twice (100), and polls stats at
 * 1 unit/minute — a 2-hour session stays near 270 units, far under
 * the 1,000-unit guardrail, which itself sits far under Google's
 * 10,000-unit default project quota that the chat provider's
 * separate ledger guards.
 *
 * Two ledgers guard one Google pool, so NEITHER is authoritative:
 * a `quotaExceeded` answer from the API always wins (terminal for
 * the day, honest message), exactly like the chat provider.
 *
 * Pure Kotlin with no Android dependencies.
 */
object DirectQuota {
    const val PREFS = "mgs_direct_prefs"
    const val KEY_LEDGER = "youtube_direct_ledger_v1"
    const val DAY_CAP = 1_000

    /**
     * Spend [cost] at [wallMs] against the [stored] ledger encoding.
     * Returns the new ledger + its encoding, or null when the
     * guardrail refuses (caller must stop BEFORE the network call).
     */
    fun spend(stored: String?, wallMs: Long, cost: Int): Pair<ChatQuotaLedger, String>? {
        val ledger = ChatQuotaLedger.decode(stored) ?: ChatQuotaLedger()
        val next = ledger.trySpend(wallMs, cost, DAY_CAP) ?: return null
        return next to next.encode()
    }

    /** Units spent today (for the dashboard's quota line). */
    fun spentToday(stored: String?, wallMs: Long): Int {
        return (ChatQuotaLedger.decode(stored) ?: ChatQuotaLedger()).spentAt(wallMs)
    }
}
