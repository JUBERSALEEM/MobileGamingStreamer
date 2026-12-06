package com.jubersaleem.mobilegamingstreamer.capture

/** EGL-owner recovery for a changed capture size. One rebind is permitted per
 * uninterrupted missing-frame episode; repeated resizes cannot renew it or the
 * caller's original freshness deadline. A returned rebind is not a fresh frame. */
internal class CaptureResizeRecovery(private val retryAfterMs: Long = 2_000) {
    enum class Outcome { NOT_DUE, REBOUND_UNVERIFIED, FAILED }
    private var waiting = false
    var attempted = false
        private set
    fun resized() {
        if (!waiting) attempted = false
        waiting = true
    }
    fun acquired() { waiting = false; attempted = false }
    fun attempt(now: Long, waitingSinceMs: Long, rebind: () -> Boolean): Outcome {
        if (!waiting || attempted || now < waitingSinceMs || now - waitingSinceMs < retryAfterMs) return Outcome.NOT_DUE
        attempted = true
        return try { if (rebind()) Outcome.REBOUND_UNVERIFIED else Outcome.FAILED }
        catch (_: Exception) { Outcome.FAILED }
    }
}
