package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * P4 accurate Direct quota accounting (pure).
 *
 * The guardrail reserves units BEFORE each API call (spend-first —
 * the call must never run uncapped), then settles the reservation
 * once the outcome is known:
 *
 * - request reached YouTube (any HTTP answer, success or API error)
 *   → COMMIT: Google counts processed requests, including ones that
 *   answer 4xx/5xx, so the reservation stands.
 * - rejection that proves non-processing (`quotaExceeded`,
 *   `dailyLimitExceeded`, `rateLimitExceeded`) → REFUND: the request
 *   was refused before processing, so charging it would double-bill
 *   the retry loop into a false lockout.
 * - transport failure (DNS/TLS/timeout/IO, outcome unknown) →
 *   COMMIT: a timeout can land server-side after the client gives up,
 *   so the conservative charge stands. Timeouts stay bounded by the
 *   caller's retry discipline, not by refunds.
 * - local pre-request failure (guardrail refusal, blank id, invalid
 *   parameter rejected before the wire) → never reserved at all.
 *
 * The API remains authoritative: a `quotaExceeded` answer still fails
 * the operation terminally for the day — the refund only keeps the
 * LOCAL ledger honest so unrelated calls keep their remaining budget.
 *
 * Pure Kotlin with no Android dependencies.
 */
object QuotaAccounting {
    enum class Settlement {
        /** The reservation stands (processed or ambiguous). */
        COMMIT,
        /** Return the reservation (provably unprocessed). */
        REFUND
    }

    /**
     * Reasons that prove the request was refused before processing
     * (never billed by Google).
     */
    private val UNPROCESSED_REASONS = setOf(
        "quotaExceeded",
        "dailyLimitExceeded",
        "rateLimitExceeded"
    )

    /** Settle one API outcome. Never throws. */
    fun settle(outcome: YouTubeChatApi.ApiOutcome<*>): Settlement {
        return try {
            when (outcome) {
                is YouTubeChatApi.ApiOutcome.Ok -> Settlement.COMMIT
                is YouTubeChatApi.ApiOutcome.Error ->
                    if (outcome.error.reason in UNPROCESSED_REASONS) Settlement.REFUND
                    else Settlement.COMMIT
                YouTubeChatApi.ApiOutcome.TransportFailed -> Settlement.COMMIT
            }
        } catch (_: Exception) {
            Settlement.COMMIT
        }
    }

    /** True when [reason] proves non-processing (refund-eligible). */
    fun isUnprocessed(reason: String): Boolean = reason in UNPROCESSED_REASONS
}
