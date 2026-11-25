package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind
import com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle

/**
 * The state the floating card and pill show. Every value comes from a real
 * source: the service's broadcast status (active flag and status message)
 * or a stop the user has confirmed. Nothing is inferred from a timer.
 */
enum class FloatingStatus { IDLE, STARTING, RECONNECTING, LIVE, STOPPING, ERROR }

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
    stopRequested: Boolean
): FloatingStatus = when {
    active && stopRequested -> FloatingStatus.STOPPING
    active -> FloatingStatus.LIVE
    kind == BroadcastStatusKind.STARTING && stopRequested -> FloatingStatus.STOPPING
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

/** The word the card and tests show for each state. */
fun FloatingStatus.label(): String = when (this) {
    FloatingStatus.IDLE -> "IDLE"
    FloatingStatus.STARTING -> "STARTING"
    FloatingStatus.RECONNECTING -> "RECONNECTING"
    FloatingStatus.LIVE -> "LIVE"
    FloatingStatus.STOPPING -> "STOPPING"
    FloatingStatus.ERROR -> "ERROR"
}
