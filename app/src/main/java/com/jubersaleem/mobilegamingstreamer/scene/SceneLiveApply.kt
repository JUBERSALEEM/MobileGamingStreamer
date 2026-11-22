package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K8 explicit push-live policy, R9 delivery-confirmed. Layer edits never
 * reach the live stream by themselves (H8 switch-only still holds); the
 * staged edits of the ACTIVE scene go live only through the explicit
 * push action, and only when they are streamable. Pure Kotlin:
 * no Android, threads, or I/O.
 *
 * R9 closes the K8 optimism gap: K8 recorded the pushed bytes as the
 * delivery truth at SEND time, so a service-side refusal left the UI
 * believing IN_SYNC while the stream still showed last-good. Now the
 * last-CONFIRMED encoding is the truth, and every delivery resolves
 * through the service ack (EXTRA_STATUS_DELIVERY):
 * - APPLIED: the ack confirms the staged bytes are what's live. Sticky
 *   until the next edit (replaces IN_SYNC after your push/switch —
 *   informative, not redundant: it names the cause).
 * - FAILED: the service refused/failed the delivery. The confirmed
 *   encoding is untouched (last-good kept by construction) and the
 *   push re-arms for a retry of the same bytes.
 *
 * Conventions (pinned by tests):
 * - Status derives from delivery truth only — broadcast state,
 *   whether the edited scene is the active one, the staged
 *   encoding, the last-confirmed encoding, and the last delivery
 *   outcome. No UI state leaks in, so controls can never ride
 *   into the output.
 * - STAGED_INVALID (staged edits with zero streamable layers)
 *   disables the push: invalid edits keep the last-good stream,
 *   never blank it with a null push.
 * - Failed outcomes are scoped to their bytes: editing after a
 *   failure returns to STAGED (the old outcome is forgotten, not
 *   cleared — it simply stops matching).
 * - A push in flight disables the push (separate [canPush] flag,
 *   not a status — the millisecond window needs no vocabulary).
 */
enum class LiveApplyStatus {
    NOT_LIVE,
    IN_SYNC,
    STAGED,
    STAGED_INVALID,
    APPLIED,
    FAILED
}

/** Last delivery outcome (R9 ack resolution). Null = no delivery yet. */
enum class DeliveryOutcome {
    APPLIED,
    FAILED
}

internal object SceneLiveApply {
    /**
     * Delivery status for the edited scene: live only while
     * broadcasting the active scene; outcome states win while the
     * staged bytes still equal the delivered bytes; staged only when
     * the staged encoding differs from the last confirmation; invalid
     * when the staged side has nothing streamable to send.
     */
    fun statusFor(
        broadcasting: Boolean,
        isActiveScene: Boolean,
        stagedEncoding: String?,
        liveEncoding: String?,
        lastOutcome: DeliveryOutcome? = null,
        lastOutcomeEncoding: String? = null
    ): LiveApplyStatus {
        if (!broadcasting || !isActiveScene) return LiveApplyStatus.NOT_LIVE
        if (lastOutcome == DeliveryOutcome.FAILED &&
            stagedEncoding == lastOutcomeEncoding &&
            stagedEncoding != liveEncoding
        ) {
            return LiveApplyStatus.FAILED
        }
        if (lastOutcome == DeliveryOutcome.APPLIED &&
            stagedEncoding == lastOutcomeEncoding
        ) {
            return LiveApplyStatus.APPLIED
        }
        if (stagedEncoding == liveEncoding) return LiveApplyStatus.IN_SYNC
        if (stagedEncoding == null) return LiveApplyStatus.STAGED_INVALID
        return LiveApplyStatus.STAGED
    }

    /**
     * The push action arms for staged, streamable edits (and for a
     * FAILED retry of the same bytes) — never while a push is already
     * in flight (the ack resolves it either way).
     */
    fun canPush(status: LiveApplyStatus, pushInFlight: Boolean = false): Boolean =
        (status == LiveApplyStatus.STAGED || status == LiveApplyStatus.FAILED) && !pushInFlight

    /**
     * Last-good guard: the pushable encoding, or null unless the
     * status is STAGED or FAILED (the sender transmits only non-null).
     */
    fun pushEncoding(stagedEncoding: String?, status: LiveApplyStatus): String? =
        if (status == LiveApplyStatus.STAGED || status == LiveApplyStatus.FAILED) {
            stagedEncoding
        } else {
            null
        }

    /** Editor pill vocabulary (NOT_LIVE shows no pill). */
    fun pillLabel(status: LiveApplyStatus): String? = when (status) {
        LiveApplyStatus.NOT_LIVE -> null
        LiveApplyStatus.IN_SYNC -> "LIVE"
        LiveApplyStatus.STAGED -> "STAGED"
        LiveApplyStatus.STAGED_INVALID -> "INVALID"
        LiveApplyStatus.APPLIED -> "APPLIED"
        LiveApplyStatus.FAILED -> "FAILED"
    }
}
