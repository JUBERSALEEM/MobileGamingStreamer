package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Render-owner priority rule for the optional local monitor.
 *
 * Broadcast submission owns the render thread: preview may only run after every
 * due output has been submitted and the render owner is still on its ideal
 * presentation schedule. A refused handoff or a deadline lag means the GPU is
 * already behind, so spending another GL draw + EGL fence on the monitor would
 * directly starve the live encoded outputs (backpressure, stale frames,
 * intermittent freeze and macroblocked recovery frames on the receiver).
 *
 * This does NOT lower the preview refresh cap: a healthy cool phone still
 * renders the monitor at the display-refresh-aware [ThermalWorkloadMonitor.previewFps].
 * Pure Kotlin so the boundary is unit-testable without Android types.
 */
internal object BroadcastPreviewYield {
    /** One 60 Hz frame of acceptable render-owner lag before preview yields. */
    const val MAX_LAG_NS = 16_000_000L

    fun shouldDrawPreview(
        nowNs: Long,
        sessionEpochNs: Long,
        idealPtsNs: Long,
        allBroadcastSubmitted: Boolean
    ): Boolean = shouldDrawPreview((nowNs - sessionEpochNs) - idealPtsNs, allBroadcastSubmitted)

    /** Lag directly from each due output's ideal clock; no single shared PTS. */
    fun shouldDrawPreview(maxOutputLagNs: Long, allBroadcastSubmitted: Boolean): Boolean =
        allBroadcastSubmitted && maxOutputLagNs <= MAX_LAG_NS
}
