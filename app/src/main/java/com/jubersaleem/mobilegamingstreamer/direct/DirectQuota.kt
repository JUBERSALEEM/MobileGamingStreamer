package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger

/**
 * N3 YouTube Direct quota guardrail (pure).
 *
 * The control plane (provision + transitions + stats polls) spends
 * from its own day-capped ledger, persisted by the callers
 * (activity provisions, service transitions/polls) under one shared
 * prefs slot. Provisioning and LIVE transitions may use the whole
 * cap. Viewer stats polls (1 unit every 20 s, about 360 units for a
 * 2-hour session) may only use the cap minus [LIVE_RESERVE], so a
 * busy day of polling can never starve the LIVE transition, which is
 * what keeps YouTube chat from attaching. The cap itself sits far
 * under Google's 10,000-unit default project quota that the chat
 * provider's separate ledger guards.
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

    /** Units kept back from viewer stats for LIVE transitions (five at 50 each). */
    const val LIVE_RESERVE = 300

    /**
     * Spend [cost] at [wallMs] against the [stored] ledger encoding.
     * Returns the new ledger + its encoding, or null when the
     * guardrail refuses (caller must stop BEFORE the network call).
     */
    fun spend(
        stored: String?,
        wallMs: Long,
        cost: Int,
        cap: Int = DAY_CAP
    ): Pair<ChatQuotaLedger, String>? {
        val ledger = ChatQuotaLedger.decode(stored) ?: ChatQuotaLedger()
        val next = ledger.trySpend(wallMs, cost, cap) ?: return null
        return next to next.encode()
    }

    /**
     * P4 refund: return [cost] units of a reservation the API provably
     * never processed (see [QuotaAccounting.settle]). Same-day only
     * (a rolled-over ledger is already zero), floored at zero, never
     * throws. Returns the encoding the caller must persist.
     */
    fun refund(stored: String?, wallMs: Long, cost: Int): String {
        return try {
            val ledger = ChatQuotaLedger.decode(stored) ?: return ChatQuotaLedger().encode()
            val bucket = wallMs / ChatQuotaLedger.DAY_MS
            if (bucket != ledger.dayBucket || cost <= 0) return ledger.encode()
            ledger.copy(spentUnits = (ledger.spentUnits - cost).coerceAtLeast(0)).encode()
        } catch (_: Exception) {
            try {
                ChatQuotaLedger.decode(stored)?.encode() ?: ChatQuotaLedger().encode()
            } catch (_: Exception) {
                ChatQuotaLedger().encode()
            }
        }
    }

    /** Units spent today (for the dashboard's quota line). */
    fun spentToday(stored: String?, wallMs: Long): Int {
        return (ChatQuotaLedger.decode(stored) ?: ChatQuotaLedger()).spentAt(wallMs)
    }
}
