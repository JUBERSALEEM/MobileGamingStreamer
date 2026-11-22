package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K8 explicit push-live policy. Layer edits never reach the live
 * stream by themselves (H8 switch-only still holds); the staged
 * edits of the ACTIVE scene go live only through the explicit
 * push action, and only when they are streamable. Pure Kotlin:
 * no Android, threads, or I/O.
 *
 * Conventions (pinned by tests):
 * - Status derives from delivery truth only — broadcast state,
 *   whether the edited scene is the active one, the staged
 *   encoding, and the last-pushed encoding. No UI state leaks in,
 *   so controls can never ride into the output.
 * - STAGED_INVALID (staged edits with zero streamable layers)
 *   disables the push: invalid edits keep the last-good stream,
 *   never blank it with a null push.
 * - Equal encodings (including null == null before anything
 *   streamable exists) mean IN_SYNC — nothing pending.
 */
enum class LiveApplyStatus {
    NOT_LIVE,
    IN_SYNC,
    STAGED,
    STAGED_INVALID
}

internal object SceneLiveApply {
    /**
     * Delivery status for the edited scene: live only while
     * broadcasting the active scene; staged only when the staged
     * encoding differs from the last push; invalid when the staged
     * side has nothing streamable to send.
     */
    fun statusFor(
        broadcasting: Boolean,
        isActiveScene: Boolean,
        stagedEncoding: String?,
        liveEncoding: String?
    ): LiveApplyStatus {
        if (!broadcasting || !isActiveScene) return LiveApplyStatus.NOT_LIVE
        if (stagedEncoding == liveEncoding) return LiveApplyStatus.IN_SYNC
        if (stagedEncoding == null) return LiveApplyStatus.STAGED_INVALID
        return LiveApplyStatus.STAGED
    }

    /** The push action arms only for staged, streamable edits. */
    fun canPush(status: LiveApplyStatus): Boolean = status == LiveApplyStatus.STAGED

    /**
     * Last-good guard: the pushable encoding, or null unless the
     * status is STAGED (the sender transmits only non-null).
     */
    fun pushEncoding(stagedEncoding: String?, status: LiveApplyStatus): String? =
        if (status == LiveApplyStatus.STAGED) stagedEncoding else null

    /** Editor pill vocabulary (NOT_LIVE shows no pill). */
    fun pillLabel(status: LiveApplyStatus): String? = when (status) {
        LiveApplyStatus.NOT_LIVE -> null
        LiveApplyStatus.IN_SYNC -> "LIVE"
        LiveApplyStatus.STAGED -> "STAGED"
        LiveApplyStatus.STAGED_INVALID -> "INVALID"
    }
}
