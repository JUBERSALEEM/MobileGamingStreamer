package com.jubersaleem.mobilegamingstreamer.capture

/** Render-owner state. Arrival, acquisition and producer progress are distinct.
 * Callback silence alone is QUIET (possibly static), never proof of a frozen game.
 * Repeated acquisition of the same producer timestamp with continuing callbacks
 * is a confirmed lack of producer progress. No projection token is reused.
 */
internal class CaptureFrameHealth(private val startedMs: Long) {
    enum class State { STARTING, WAITING_FOR_FRESH_FRAME, RUNNING, QUIET, STALLED, STOPPING, STOPPED }
    var state = State.STARTING; private set
    private var producerTimestamp: Long? = null
    private var lastProgressMs = startedMs
    private var duplicateSinceMs: Long? = null
    private var duplicateAtMs: Long? = null
    fun resizing() {
        if (state != State.STOPPED && state != State.STOPPING && state != State.STALLED)
            state = State.WAITING_FOR_FRESH_FRAME
    }
    fun acquired(timestampNs: Long, nowMs: Long, afterResizeBoundary: Boolean): Boolean {
        if (state in terminal || !afterResizeBoundary) return false
        // A new callback is not a new frame when the producer clock is invalid
        // or moves backwards. Retain the previous high-water mark until the
        // producer advances past it or the capture owner creates a new generation.
        if (timestampNs < 0 || nowMs < lastProgressMs || producerTimestamp?.let { timestampNs < it } == true) {
            duplicateSinceMs = null; duplicateAtMs = null
            state = State.WAITING_FOR_FRESH_FRAME
            return false
        }
        if (producerTimestamp == timestampNs) {
            if (duplicateSinceMs == null) duplicateSinceMs = nowMs
            duplicateAtMs = nowMs
            return false
        }
        producerTimestamp = timestampNs
        lastProgressMs = nowMs
        duplicateSinceMs = null; duplicateAtMs = null
        state = State.RUNNING
        return true
    }
    fun tick(nowMs: Long): State {
        if (state in terminal) return state
        val duplicateStart = duplicateSinceMs
        // Only continuing duplicate callbacks confirm this failure; a static
        // producer that emits no new buffers must not be killed by a timer.
        if (duplicateStart != null && nowMs - duplicateStart >= 10_000 &&
            duplicateAtMs?.let { nowMs - it in 0..1_000 } == true) state = State.STALLED
        else if (state == State.RUNNING && nowMs - lastProgressMs >= 10_000) state = State.QUIET
        return state
    }
    fun stopping() { if (state != State.STOPPED) state = State.STOPPING }
    fun stopped() { state = State.STOPPED }
    private val terminal = setOf(State.STALLED, State.STOPPING, State.STOPPED)
}
