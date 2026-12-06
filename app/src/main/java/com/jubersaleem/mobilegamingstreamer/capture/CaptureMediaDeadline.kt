package com.jubersaleem.mobilegamingstreamer.capture

/** A connected output cannot produce video while its common capture is absent.
 * Only its media deadline is deferred; an unconnected transport still times out.
 * A fresh acquisition grants one bounded, post-capture delivery window. */
internal object CaptureMediaDeadline {
    fun deferMs(state: PipelineState?, suspended: Boolean, hasFrame: Boolean,
                resumedAt: Long, now: Long, mediaTimeoutMs: Long): Long {
        if (state != PipelineState.CONNECTED) return 0
        if (suspended || !hasFrame) return 1_000
        if (resumedAt <= 0 || now < resumedAt) return 0
        return (mediaTimeoutMs - (now - resumedAt)).coerceAtLeast(0)
    }
}
