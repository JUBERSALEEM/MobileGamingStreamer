package com.arcstream.studio.ui.model

/** Presentation-time arithmetic for the real video decoder; the monotonic clock is supplied by the caller. */
object VideoPlaybackClock {
    fun positionMs(elapsedMs: Long, durationMs: Long, loop: Boolean): Long {
        if (durationMs <= 0L) return 0L
        val elapsed = elapsedMs.coerceAtLeast(0L)
        return if (loop) elapsed % durationMs else elapsed.coerceAtMost(durationMs)
    }

    fun ended(elapsedMs: Long, durationMs: Long, loop: Boolean): Boolean =
        durationMs > 0L && !loop && elapsedMs >= durationMs
}
