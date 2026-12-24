package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Video-specific delivery watchdog for one output; confined to the engine's
 * recovery scheduler. Uses ONLY `DeliveryStats.generation()` plus the
 * `lastVideoMs` / `lastAudioMs` socket-write timestamps from the current
 * generation: never aggregate bytes, bitrate callbacks, queue depth or
 * sent-frame counters. Audio-only traffic therefore cannot mask a video stall.
 */
internal class OutputProgressWatchdog(
    private val stallMs: Long = VideoStallDetector.DEFAULT_STALL_MS
) {
    private val detector = VideoStallDetector(stallMs = stallMs)

    fun stalled(
        currentGeneration: Long,
        lastVideoMs: Long?,
        lastAudioMs: Long?,
        nowMs: Long
    ): VideoStallDetector.Verdict = detector.observe(currentGeneration, lastVideoMs, lastAudioMs, nowMs)

    fun reset() = detector.reset()
}
