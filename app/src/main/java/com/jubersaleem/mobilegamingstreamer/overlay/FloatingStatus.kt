package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind
import com.jubersaleem.mobilegamingstreamer.BroadcastStatusMessages
import com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle

/**
 * The state the floating card and pill show. Every value comes from a real
 * source: the service's broadcast status (active flag and status message)
 * or a stop the user has confirmed. Nothing is inferred from a timer.
 */
enum class FloatingStatus { IDLE, STARTING, RECONNECTING, LIVE, DEGRADED, PARTIAL, STOPPING, ERROR }

/**
 * Maps the broadcast status to a floating state.
 *
 * - LIVE only when the service reports the broadcast active.
 * - STOPPING only after the user has confirmed a stop while a broadcast is
 *   live or starting. It ends when the service stops reporting either.
 * - RECONNECTING when the service reports a socket-recovery line during startup.
 *
 * Pure Kotlin, so it is unit-tested without Android.
 */
fun floatingStatusFor(
    kind: BroadcastStatusKind,
    active: Boolean,
    message: String,
    stopRequested: Boolean,
    capturePhase: String = "ACTIVE"
): FloatingStatus = when {
    active && stopRequested -> FloatingStatus.STOPPING
    active && com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy.isInterrupted(
        runCatching { com.jubersaleem.mobilegamingstreamer.capture.CapturePhase.valueOf(capturePhase) }
            .getOrDefault(com.jubersaleem.mobilegamingstreamer.capture.CapturePhase.ACTIVE)
    ) -> if (capturePhase == com.jubersaleem.mobilegamingstreamer.capture.CapturePhase.RECOVERING.name)
        FloatingStatus.RECONNECTING else FloatingStatus.DEGRADED
    message.startsWith(BroadcastStatusMessages.DEGRADED_PREFIX) -> FloatingStatus.DEGRADED
    active -> FloatingStatus.LIVE
    // A dual session with some outputs live and some not. It is never LIVE, and
    // it keeps a stop control because it is still on the air. Matched by the
    // service's message prefix before the keyword classifier, which could read
    // the failed output's wording as an error.
    message.startsWith(BroadcastStatusMessages.PARTLY_LIVE_PREFIX) && stopRequested ->
        FloatingStatus.STOPPING
    message.startsWith(BroadcastStatusMessages.PARTLY_LIVE_PREFIX) -> FloatingStatus.PARTIAL
    (kind == BroadcastStatusKind.STARTING || kind == BroadcastStatusKind.RECONNECTING) && stopRequested ->
        FloatingStatus.STOPPING
    kind == BroadcastStatusKind.RECONNECTING -> FloatingStatus.RECONNECTING
    kind == BroadcastStatusKind.STARTING && message.contains("reconnect", ignoreCase = true) ->
        FloatingStatus.RECONNECTING
    kind == BroadcastStatusKind.STARTING -> FloatingStatus.STARTING
    kind == BroadcastStatusKind.ERROR -> FloatingStatus.ERROR
    else -> FloatingStatus.IDLE
}

/**
 * LIVE needs the destination's own confirmation when a YouTube Direct session is
 * in progress. The service reports `active` as soon as the RTMP socket is
 * sending media, which is not the same as YouTube reporting the broadcast live.
 *
 * - [directPhase] IDLE (the default, and the value for a custom RTMP session):
 *   no lifecycle signal exists, so the status is returned unchanged.
 * - Any other phase with [directLiveConfirmed] false: LIVE is not claimed. A
 *   FAILED phase is an ERROR, RECONNECTING stays RECONNECTING, and anything else
 *   is STARTING.
 */
fun FloatingStatus.gatedByLifecycle(directPhase: String, directLiveConfirmed: Boolean): FloatingStatus {
    if (this != FloatingStatus.LIVE) return this
    val phases = DirectLifecycle.DirectPhase
    if (directPhase == phases.IDLE || directLiveConfirmed) return this
    return when (directPhase) {
        phases.FAILED -> FloatingStatus.ERROR
        phases.RECONNECTING -> FloatingStatus.RECONNECTING
        else -> FloatingStatus.STARTING
    }
}

/**
 * P0 GO-LIVE startup promotion: the ACTIVITY-side Direct phases
 * (before the RTMP service exists) must be visible on the overlay
 * too. Without this, an armed overlay shows a bare IDLE chip through
 * the whole prepare/auth/provision/consent window — and, worst, AFTER
 * a failed GO LIVE (the reported misleading-IDLE defect).
 *
 * - FAILED → ERROR (the failure reason travels on the status message).
 * - PROVISIONING on an otherwise IDLE chip → STARTING (honest work in
 *   flight; never LIVE).
 * - Everything else returns the input unchanged (STARTING/LIVE and the
 *   service-owned states are already correct or more specific).
 *
 * Pure — unit-tested alongside [gatedByLifecycle].
 */
fun FloatingStatus.withDirectPhase(directPhase: String): FloatingStatus {
    val phases = DirectLifecycle.DirectPhase
    return when {
        directPhase == phases.FAILED -> FloatingStatus.ERROR
        directPhase == phases.PROVISIONING && this == FloatingStatus.IDLE ->
            FloatingStatus.STARTING
        else -> this
    }
}

/** The word the card and tests show for each state. */
fun FloatingStatus.label(): String = when (this) {
    FloatingStatus.IDLE -> "IDLE"
    FloatingStatus.STARTING -> "STARTING"
    FloatingStatus.RECONNECTING -> "RECONNECTING"
    FloatingStatus.DEGRADED -> "DEGRADED"
    FloatingStatus.LIVE -> "LIVE"
    FloatingStatus.PARTIAL -> "PARTLY LIVE"
    FloatingStatus.STOPPING -> "STOPPING"
    FloatingStatus.ERROR -> "ERROR"
}
