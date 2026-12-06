package com.jubersaleem.mobilegamingstreamer.capture

/** A shared-codec callback observation, not sender or receiver FPS. Confined to
 * the service handler; sample time is captured before posting from the codec.
 * Session identity and monotonic ordering prevent queued old callbacks from
 * refreshing a later session or disguising a delayed observation as current. */
internal class RecentEncoderFps {
    private var session = -1L
    private var fps = 0
    private var at = 0L

    fun begin(sessionId: Long) { session = sessionId; fps = 0; at = 0L }

    fun record(sessionId: Long, value: Int, sampledAtMs: Long, deliveredAtMs: Long): Boolean {
        if (sessionId != session || value <= 0 || sampledAtMs <= at ||
            fresh(value, sampledAtMs, deliveredAtMs) == 0) return false
        fps = value
        at = sampledAtMs
        return true
    }

    fun value(sessionId: Long, nowMs: Long): Int =
        if (sessionId == session) fresh(fps, at, nowMs) else 0

    fun sampledAt(sessionId: Long): Long = if (sessionId == session) at else 0L

    companion object {
        const val MAX_AGE_MS = 5_000L
        fun fresh(fps: Int, sampledAtMs: Long, nowMs: Long): Int =
            if (fps > 0 && sampledAtMs > 0 && nowMs >= sampledAtMs &&
                nowMs - sampledAtMs <= MAX_AGE_MS) fps else 0
    }
}
