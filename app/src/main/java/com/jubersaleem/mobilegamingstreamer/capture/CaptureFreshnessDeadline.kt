package com.jubersaleem.mobilegamingstreamer.capture

/** EGL-owner state. A second resize cannot indefinitely postpone a missing-frame failure.
 * A generation labels a size request, not proof that Android produced a buffer of that size.
 */
internal class CaptureFreshnessDeadline(startedMs: Long) {
    var generation: Long = 0; private set
    var waitingSinceMs: Long = startedMs; private set
    var awaitingFrame: Boolean = true; private set

    fun resized(nowMs: Long) {
        generation++
        if (!awaitingFrame) waitingSinceMs = nowMs
        awaitingFrame = true
    }

    fun acquired() { awaitingFrame = false }

    fun timedOut(nowMs: Long): Boolean = awaitingFrame &&
        CaptureFrameGate.timedOut(nowMs - waitingSinceMs)
}
