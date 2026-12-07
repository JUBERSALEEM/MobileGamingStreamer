package com.jubersaleem.mobilegamingstreamer.capture

/** A status snapshot must belong to the current process and ASI session.
 * This is a display fence, not proof of output or a control authorization. */
internal object StatusObservationFence {
    fun current(observed: String?, owner: String): Boolean =
        owner.isNotBlank() && observed == owner

    /**
     * Validates an in-process status broadcast snapshot.
     *
     * Real service broadcasts always carry [observedOwner] matching [currentOwner].
     * Whenever [hasOwnerExtra] or [observedOwner] is present, it must match [current]
     * and cannot regress [currentWallStart] within the same owner.
     *
     * Missing-owner compatibility is limited to synthetic snapshots when no owned
     * session has been observed ([lastAcceptedOwner] == null), [broadcastOwnsCapture]
     * is false, [incomingWallStart] is positive and monotonic (>= [currentWallStart]),
     * and an active session is not deactivated without an owner.
     */
    fun acceptsBroadcast(
        hasOwnerExtra: Boolean,
        observedOwner: String?,
        currentOwner: String,
        lastAcceptedOwner: String? = null,
        incomingWallStart: Long = 0L,
        currentWallStart: Long = 0L,
        incomingActive: Boolean = false,
        currentActive: Boolean = false,
        broadcastOwnsCapture: Boolean = false
    ): Boolean {
        if (currentOwner.isBlank()) return false
        if (hasOwnerExtra || observedOwner != null) {
            if (!current(observedOwner, currentOwner)) return false
            if (lastAcceptedOwner == currentOwner && currentWallStart > 0L) {
                if (incomingWallStart in 1 until currentWallStart) return false
                if (incomingActive && incomingWallStart <= 0L) return false
            }
            return true
        }
        if (lastAcceptedOwner != null || broadcastOwnsCapture) return false
        if (incomingWallStart <= 0L || incomingWallStart < currentWallStart) return false
        if (currentActive && !incomingActive) return false
        return true
    }
}
