package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger

/**
 * YouTube Direct quota guardrail (pure).
 *
 * ONE Google pool (default 10,000 units/day, reset midnight Pacific)
 * feeds chat AND the Direct control plane, so this ledger and the
 * chat ledger ([ChatQuotaLedger], cap in [YouTubeChatApi
 * .DEFAULT_DAY_CAP]) are coordinated partitions of one budget:
 *
 *   chat ledger (device estimate)      8,400
 *   Direct control plane                 600   provision, transitions,
 *                                              Studio discovery, metadata,
 *                                              identity
 *   viewer stats                         400   1 unit per poll; the 60 s
 *                                              NORMAL pace needs 360 for
 *                                              six hours
 *   -------------------------------------------
 *   device-estimate ceiling            9,400   (600 headroom for calls
 *                                              outside the partitions,
 *                                              e.g. thumbnails.set)
 *
 * The caps are CEILINGS, not targets: an honest six-hour session
 * spends roughly 30–120 control units (a worst-case fresh provision is
 * 5 units at the official 2026-11 costs) and ~360 stats units. Stats
 * is capped separately so polling can never starve the transitions
 * that attach YouTube chat. With the 5 s chat-freshness option the
 * chat ledger halts polling locally after about 2 h 20 m — the UI
 * labels this honestly as a device estimate; the API's
 * `quotaExceeded` stays authoritative for the real pool either way,
 * exactly like the chat provider.
 *
 * Pure Kotlin with no Android dependencies (the Pacific day boundary
 * comes from [ChatQuotaLedger.dayKey]).
 */
object DirectQuota {
    const val PREFS = "mgs_direct_prefs"
    const val KEY_LEDGER = "youtube_direct_ledger_v1"
    const val KEY_STATS_LEDGER = "youtube_direct_stats_ledger_v1"

    /** Control-plane ceiling: provision + transitions + discovery + metadata + identity. */
    const val CONTROL_CAP = 600

    /** Viewer-stats ceiling: 1 unit per poll; 360 covers six hours at the 60 s NORMAL pace. */
    const val STATS_CAP = 400

    /**
     * Spend [cost] at [wallMs] against the [stored] ledger encoding.
     * Returns the new ledger + its encoding, or null when the
     * guardrail refuses (caller must stop BEFORE the network call).
     */
    fun spend(
        stored: String?,
        wallMs: Long,
        cost: Int,
        cap: Int
    ): Pair<ChatQuotaLedger, String>? {
        val ledger = ChatQuotaLedger.decode(stored) ?: ChatQuotaLedger()
        val next = ledger.trySpend(wallMs, cost, cap) ?: return null
        return next to next.encode()
    }

    /**
     * Refund: return [cost] units of a reservation the API provably
     * never processed (see [QuotaAccounting.settle]). Same-day only
     * (a rolled-over ledger is already zero), floored at zero, never
     * throws. Returns the encoding the caller must persist.
     */
    fun refund(stored: String?, wallMs: Long, cost: Int): String {
        return try {
            val ledger = ChatQuotaLedger.decode(stored) ?: return ChatQuotaLedger().encode()
            val bucket = ChatQuotaLedger.dayKey(wallMs)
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

    /**
     * Device-side estimate of units spent today in one ledger slot
     * (for the dashboard's quota line — a local accounting figure,
     * NOT a Cloud Console measurement).
     */
    fun spentToday(stored: String?, wallMs: Long): Int {
        return (ChatQuotaLedger.decode(stored) ?: ChatQuotaLedger()).spentAt(wallMs)
    }
}
