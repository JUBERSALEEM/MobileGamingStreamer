package com.jubersaleem.mobilegamingstreamer.direct

import com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase

/**
 * Pure decisions behind YouTube LIVE confirmation. The authenticated
 * liveBroadcasts lifecycle is the only authority for LIVE; an RTMP socket
 * sending frames is never evidence of it.
 *
 * - [canConfirmFromLifecycle]: a lifecycle poll may confirm LIVE from any
 *   phase that still expects a YouTube verdict. FAILED is included so a
 *   verifier that gave up (sign-in unavailable, or the deadline passed) does
 *   not strand the overlay when YouTube reports the broadcast live later.
 * - [verifyDeadlinePassed]: the LIVE verifier must give up on time even while
 *   sign-in is unavailable, so it cannot spin forever in STARTING.
 */
object DirectLiveConfirmation {

    fun canConfirmFromLifecycle(phase: String): Boolean = when (phase) {
        DirectPhase.STARTING,
        DirectPhase.RECONNECTING,
        DirectPhase.FAILED,
        DirectPhase.PROVISIONING -> true
        else -> false
    }

    fun verifyDeadlinePassed(nowMs: Long, deadlineMs: Long): Boolean = nowMs >= deadlineMs

    /** Shown when YouTube status cannot be read because sign-in needs a user action. */
    const val SIGN_IN_UNAVAILABLE_DETAIL =
        "YouTube LIVE status unavailable: sign-in needed to verify the broadcast."
}
