package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.ChatQuotaLedger

/**
 * YouTube Direct quota guardrail (pure).
 *
 * Device-side ledgers reserve from local cost estimates and do not
 * coordinate with Google or other devices sharing the project. The
 * official quota page documents a default 10,000-unit/day combined
 * allocation for most endpoints; project settings may differ. These
 * ledgers partition that nominal planning reference:
 *
 *   chat ledger (device estimate)      8,400
 *   Direct control plane                 600   provision, transitions,
 *                                              Studio discovery, metadata,
 *                                              identity
 *   viewer-stats estimate                 400   1 local model unit per
 *                                                videos.list attempt
 *   -------------------------------------------
 *   combined device-side ceilings       9,400   with 600 units of
 *                                                planning headroom
 *
 * The caps are ceilings, not targets. Source cadence is 5 minutes
 * NORMAL (~72 scheduled stats attempts in six hours), 10 minutes saver
 * (~36), or MANUAL after the initial poll. These are local estimates,
 * not device-run or project-measured totals. A server `quotaExceeded`
 * response remains distinct from a local guardrail refusal.
 *
 * Pure Kotlin with no Android dependencies (the Pacific day boundary
 * comes from [ChatQuotaLedger.dayKey]).
 */
object DirectQuota {
    private val reservationLock = Any()

    /** Shared process lock around read-reserve-persist across Activity and Service callers. */
    fun <T> withReservationLock(block: () -> T): T = synchronized(reservationLock, block)

    const val PREFS = "mgs_direct_prefs"
    const val KEY_LEDGER = "youtube_direct_ledger_v1"
    const val KEY_STATS_LEDGER = "youtube_direct_stats_ledger_v1"

    /** Control-plane ceiling: provision + transitions + discovery + metadata + identity. */
    const val CONTROL_CAP = 600

    /** Viewer-stats ceiling: 1 local estimate per attempt; six hours uses ~72 at NORMAL or ~36 in saver mode. */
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
        val decoded = ChatQuotaLedger.decode(stored)
        // Never turn a corrupt stored ledger into a fresh daily allowance.
        // Fail closed; the user can still stream with an independent destination.
        if (stored != null && decoded == null) return null
        val ledger = decoded ?: ChatQuotaLedger()
        val next = ledger.trySpend(wallMs, cost, cap) ?: return null
        return next to next.encode()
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
