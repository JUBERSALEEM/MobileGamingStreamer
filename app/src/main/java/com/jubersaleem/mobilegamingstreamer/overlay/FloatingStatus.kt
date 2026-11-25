package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.BroadcastStatusKind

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

/** The word the card and tests show for each state. */
fun FloatingStatus.label(): String = when (this) {
    FloatingStatus.IDLE -> "IDLE"
    FloatingStatus.STARTING -> "STARTING"
    FloatingStatus.RECONNECTING -> "RECONNECTING"
    FloatingStatus.LIVE -> "LIVE"
    FloatingStatus.STOPPING -> "STOPPING"
    FloatingStatus.ERROR -> "ERROR"
}
