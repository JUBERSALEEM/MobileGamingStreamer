package com.jubersaleem.mobilegamingstreamer.capture

/** A socket must never turn generated black pre-capture frames into capture success. */
object CaptureFrameGate {
    const val FIRST_FRAME_TIMEOUT_MS = 10_000L
    fun timedOut(elapsedMs: Long): Boolean = elapsedMs >= FIRST_FRAME_TIMEOUT_MS
}
