package com.jubersaleem.mobilegamingstreamer.capture

/** Service-thread confined attempt budget for the shared GL force-render setter.
 * Setter return is not proof of actual pacing. The caller consumes an attempt
 * immediately before touching the active GL owner, and clears it on return. */
internal class ForceRenderRetryPolicy {
    private data class Attempts(var count: Int, var lastMs: Long)
    private var session = 0L
    private val targets = mutableMapOf<Int, Attempts>()

    fun tryStart(sessionId: Long, fps: Int, now: Long): Boolean {
        if (sessionId <= 0 || fps <= 0 || now < 0) return false
        if (sessionId != session) { session = sessionId; targets.clear() }
        val attempts = targets[fps]
        if (attempts == null) {
            // Fail closed instead of dropping a failed target's history.
            if (targets.size >= MAX_TRACKED_TARGETS) return false
            targets[fps] = Attempts(1, now)
            return true
        }
        if (attempts.count >= MAX_ATTEMPTS || now < attempts.lastMs || now - attempts.lastMs < RETRY_DELAY_MS) return false
        attempts.count++
        attempts.lastMs = now
        return true
    }

    fun returned(sessionId: Long, fps: Int) {
        if (sessionId == session) targets.remove(fps)
    }

    fun exhausted(sessionId: Long, fps: Int): Boolean = session == sessionId &&
        (targets[fps]?.count?.let { it >= MAX_ATTEMPTS } ?: (targets.size >= MAX_TRACKED_TARGETS))

    companion object {
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 5_000L
        const val MAX_TRACKED_TARGETS = 32
    }
}
