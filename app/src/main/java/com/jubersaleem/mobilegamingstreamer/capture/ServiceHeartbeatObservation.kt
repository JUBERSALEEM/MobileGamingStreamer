package com.jubersaleem.mobilegamingstreamer.capture

/** A persisted wall-clock heartbeat is an observation, not resource ownership.
 * A future timestamp, clock jump, missing timestamp or delay is UNKNOWN rather
 * than proof that the foreground service has ended. Never mutates service state. */
internal object ServiceHeartbeatObservation {
    enum class State { INACTIVE, ACTIVE, UNKNOWN }
    fun assess(active: Boolean, heartbeatMs: Long, nowMs: Long): State = when {
        !active -> State.INACTIVE
        heartbeatMs <= 0 || nowMs < heartbeatMs || nowMs - heartbeatMs > 8_000 -> State.UNKNOWN
        else -> State.ACTIVE
    }
}
