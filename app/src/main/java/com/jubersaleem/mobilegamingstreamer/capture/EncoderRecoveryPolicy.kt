package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Honest classification of production encoder/transport failure events.
 *
 * The category is the DECISION CONTRACT for recovery:
 * - NETWORK and AUTH_REFUSED and CAPTURE_LOST and THERMAL are never answered by an
 *   encoder re-encode. Transport reconnects, auth, capture consent and thermal
 *   actuation each own their own recovery paths in the session; an encoder restart
 *   would be doubly wrong.
 * - INIT_FAILURE, DRAIN_ERROR, OUTPUT_STALLED and INTERNAL are true encoder faults that
 *   may be answered by a bounded safe-alternative recovery (the transaction path).
 * - INTERNAL is only attempted when the real monitor has USABLE evidence: the isolated
 *   fatal path fails first (postEncoderFailure), and the monitor owns hysteresis.
 */
internal enum class EncoderFailureCategory {
    NETWORK, THERMAL, AUTH_REFUSED, CAPTURE_LOST,
    INIT_FAILURE, DRAIN_ERROR, OUTPUT_STALLED, INTERNAL, UNKNOWN
}

internal object EncoderRecoveryPolicy {

    /** Map a platform failure reason to a category. Any unrecognised reason is UNKNOWN
     * (never a rewrite of an unclear failure into a known one). */
    fun classify(reason: FailureReason?): EncoderFailureCategory = when (reason) {
        FailureReason.AUTH_REFUSED -> EncoderFailureCategory.AUTH_REFUSED
        FailureReason.TRANSPORT_FAILED,
        FailureReason.DNS_LOOKUP_FAILED,
        FailureReason.TRANSPORT_TIMEOUT -> EncoderFailureCategory.NETWORK
        FailureReason.TLS_NEGOTIATION_FAILED -> EncoderFailureCategory.UNKNOWN
        FailureReason.TLS_VALIDATION_FAILED,
        FailureReason.TLS_DOWNGRADE_BLOCKED,
        FailureReason.INVALID_ENDPOINT,
        FailureReason.SERVER_REJECTED -> EncoderFailureCategory.UNKNOWN
        FailureReason.CAPTURE_LOST,
        FailureReason.CAPTURE_NO_FRAMES,
        FailureReason.CAPTURE_RESIZE_NO_FRAMES,
        FailureReason.CAPTURE_READ_FAILED -> EncoderFailureCategory.CAPTURE_LOST
        FailureReason.ENCODER_UNAVAILABLE -> EncoderFailureCategory.INIT_FAILURE
        FailureReason.INTERNAL -> EncoderFailureCategory.INTERNAL
        null -> EncoderFailureCategory.UNKNOWN
    }

    /** True when a bounded safe-alternative recovery may be attempted. Network, thermal,
     * auth and capture failures never are: their owners own those paths. */
    fun isRecoverable(category: EncoderFailureCategory): Boolean = when (category) {
        EncoderFailureCategory.NETWORK, EncoderFailureCategory.THERMAL,
        EncoderFailureCategory.AUTH_REFUSED, EncoderFailureCategory.CAPTURE_LOST,
        EncoderFailureCategory.UNKNOWN -> false
        EncoderFailureCategory.INIT_FAILURE, EncoderFailureCategory.DRAIN_ERROR,
        EncoderFailureCategory.OUTPUT_STALLED, EncoderFailureCategory.INTERNAL -> true
    }

    /** One-line honest reason shown in the status card when recovery is refused. */
    fun refusalReason(category: EncoderFailureCategory): String = when (category) {
        EncoderFailureCategory.NETWORK -> "Transport/network failure; reconnection, not encoder replacement, owns this recovery."
        EncoderFailureCategory.THERMAL -> "Thermal actuation owns this recovery; the encoder is not restarted."
        EncoderFailureCategory.AUTH_REFUSED -> "Authentication refused; re-encoding cannot help."
        EncoderFailureCategory.CAPTURE_LOST -> "Capture path failure; a fresh consent is required, never an encoder restart."
        EncoderFailureCategory.INIT_FAILURE -> "The encoder failed to initialise; a bounded safe-alternative recovery is the only option."
        EncoderFailureCategory.DRAIN_ERROR -> "The encoder drain failed; a bounded safe-alternative recovery is the only option."
        EncoderFailureCategory.OUTPUT_STALLED -> "The encoder stalled; a bounded safe-alternative recovery is the only option."
        EncoderFailureCategory.INTERNAL -> "Internal encoder fault; a bounded safe-alternative recovery is the only option."
        EncoderFailureCategory.UNKNOWN -> "Failure cause unknown; no automatic recovery is attempted."
    }
}
