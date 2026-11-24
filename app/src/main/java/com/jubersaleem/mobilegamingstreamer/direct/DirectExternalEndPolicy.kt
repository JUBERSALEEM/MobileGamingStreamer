package com.jubersaleem.mobilegamingstreamer.direct

/**
 * Pure decision policy for YouTube Direct broadcast lifecycle polling.
 * Detects authoritative external completion/revocation without confusing
 * transient API/network failures with a confirmed end.
 */
object DirectExternalEndPolicy {

    enum class Action {
        /** No state change; keep streaming/polling. */
        NONE,
        /** YouTube confirmed broadcast is complete/revoked; stop local resources. */
        EXTERNAL_COMPLETED,
        /** YouTube confirmed broadcast is gone/missing after being known; treat as ended. */
        BROADCAST_MISSING
    }

    data class Decision(val action: Action, val lifecycle: String?, val detail: String)

    /**
     * Decide what to do after polling the exact broadcast id.
     *
     * @param lifecycle lifeCycleStatus from getBroadcast, or null if unknown.
     * @param broadcastMissing true when getBroadcast returned Ok(null) (empty items).
     * @param stopping local stop already in progress.
     * @param alreadyHandled external completion already handled for this session.
     * @param apiError true when poll failed with API/network error (not authoritative).
     */
    fun decide(
        lifecycle: String?,
        broadcastMissing: Boolean,
        stopping: Boolean,
        alreadyHandled: Boolean,
        apiError: Boolean
    ): Decision {
        if (stopping || alreadyHandled) {
            return Decision(Action.NONE, lifecycle, "ignored: stopping=$stopping handled=$alreadyHandled")
        }
        if (apiError) {
            // Temporary API/network failure is NOT a confirmed completion.
            return Decision(Action.NONE, lifecycle, "ignored: transient poll failure")
        }
        if (broadcastMissing) {
            return Decision(Action.BROADCAST_MISSING, null, "YouTube broadcast no longer found")
        }
        val lc = lifecycle?.trim()?.lowercase()?.ifBlank { null }
        return when (lc) {
            "complete", "revoked" -> Decision(
                Action.EXTERNAL_COMPLETED,
                lc,
                "YouTube broadcast ended externally ($lc)"
            )
            else -> Decision(Action.NONE, lc, "lifecycle=$lc")
        }
    }
}
