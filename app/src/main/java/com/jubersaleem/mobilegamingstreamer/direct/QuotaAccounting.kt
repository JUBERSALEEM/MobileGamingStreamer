package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi

/**
 * Conservative local reservation policy for attempted Direct requests.
 * The app reserves before network I/O and retains that reservation for
 * successful, rejected, and transport-ambiguous outcomes. An API reason
 * or lost response is not a Google billing receipt, so the client does
 * not infer refunds. A local refusal before transport reserves nothing.
 *
 * Pure Kotlin with no Android dependencies.
 */
object QuotaAccounting {
    enum class Settlement {
        /** Keep the reservation: processed or billing outcome unknown. */
        COMMIT
    }

    /** The outcome carries no authoritative billing receipt; keep the reservation. */
    @Suppress("UNUSED_PARAMETER")
    fun settle(outcome: YouTubeChatApi.ApiOutcome<*>): Settlement = Settlement.COMMIT
}
