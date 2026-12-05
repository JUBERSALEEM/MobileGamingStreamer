package com.jubersaleem.mobilegamingstreamer.capture

/** Render-owner assessment of a single encoder's current workload, not a device
 * certification. Counts are local handoffs and codec access units, not game FPS
 * or receiver frames. Sparse/static input, rate changes, resets and gaps are unknown. */
internal class RuntimeWorkloadEvidence {
    enum class State { UNKNOWN, OBSERVING, PRESSURED, OBSERVED_SUSTAINED }
    data class Counts(val offered: Long, val submitted: Long, val encoded: Long)
    data class Assessment(val state: State, val detail: String) {
        val recoveryClear get() = state == State.OBSERVED_SUSTAINED
        val pressured get() = state == State.PRESSURED
    }
    private var previous: Counts? = null
    private var at: Long? = null
    private var fps = 0
    private var goodMs = 0L
    private var badMs = 0L

    fun sample(now: Long, targetFps: Int, counts: Counts, captureHealthy: Boolean): Assessment {
        val old = previous; val oldAt = at
        if (now < 0 || targetFps <= 0 || counts.offered < 0 || counts.submitted < 0 || counts.encoded < 0)
            return reset("Invalid counters")
        if (oldAt != null && now <= oldAt) return reset("Non-monotonic clock")
        val duration = if (oldAt == null) 0 else now - oldAt
        previous = counts; at = now
        if (old == null || duration > 5_000 || targetFps != fps || !captureHealthy ||
            counts.offered < old.offered || counts.submitted < old.submitted || counts.encoded < old.encoded) {
            fps = targetFps; goodMs = 0; badMs = 0
            return unknown("Waiting for a fresh stable workload window")
        }
        if (duration < 1_000) { goodMs = 0; badMs = 0; return unknown("Window too short") }
        val offered = counts.offered - old.offered
        val submitted = counts.submitted - old.submitted
        val encoded = counts.encoded - old.encoded
        // A mostly static scene legitimately produces far fewer frames. It cannot
        // certify capacity, and must not be treated as codec overload either.
        val expected = targetFps.toDouble() * duration / 1000.0
        if (offered < expected * 0.75 || offered == 0L || submitted > offered) {
            goodMs = 0; badMs = 0
            return unknown("Insufficient representative frame demand")
        }
        val bad = submitted < offered * .75 || encoded < submitted * .70
        if (bad) { badMs += duration; goodMs = 0 } else { goodMs += duration; badMs = 0 }
        val state = when {
            badMs >= 6_000 -> State.PRESSURED
            bad -> State.OBSERVING
            goodMs >= 30_000 -> State.OBSERVED_SUSTAINED
            else -> State.OBSERVING
        }
        return Assessment(state, "Local encoder workload $state: offered=$offered submitted=$submitted encoded=$encoded over ${duration}ms at ${targetFps}fps; not game FPS or receiver proof")
    }
    private fun reset(reason: String): Assessment {
        previous = null; at = null; fps = 0; goodMs = 0; badMs = 0
        return unknown(reason)
    }
    private fun unknown(reason: String) = Assessment(State.UNKNOWN, "Local encoder workload UNKNOWN: $reason; not a sustainability certification")
}
