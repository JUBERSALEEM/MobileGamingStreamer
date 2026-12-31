package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/**
 * Part 4 — builds ActiveWorkloadSummary entries from the ENGINE's runtime objects.
 *
 * This is the bridge between the live engine (which knows the pipeline state, the
 * encoder generation, the measured FPS and the exact observation window) and the
 * aggregate workload accounting. It is deliberately pure and bounded: no GL work,
 * no platform access, no clock reads — the caller supplies the state and the
 * current timestamps.
 *
 * Honesty rules:
 *  - a pipeline with no recorded measurement contributes an UNKNOWN entry (never a
 *    fabricated FPS or health);
 *  - a pipeline whose transport is not up is OBSERVING (counting is live but not
 *    confirmed by delivery);
 *  - terminal pipelines are FAILED;
 *  - the encoder generation that produced the window is recorded and fenced at
 *    evaluation time.
 */
internal object WorkloadSummaryBuilder {

    data class Input(
        val id: String,
        val profile: DestinationProfile,
        val running: Boolean,
        val active: Boolean,
        val terminal: Boolean,
        val transportUp: Boolean,
        val measuredFps: Int,
        val encoderGeneration: Long,
        val lastMeasuredAtMs: Long,
        val windowMs: Long = 0L,
        val failure: String? = null
    )

    fun entries(inputs: List<Input>): List<ActiveWorkloadSummary.Entry> =
        inputs.map { i ->
            val (state, measuredFps) = when {
                i.terminal -> ActiveWorkloadSummary.State.FAILED to null
                !i.running -> ActiveWorkloadSummary.State.UNKNOWN to null
                i.measuredFps <= 0 -> ActiveWorkloadSummary.State.UNKNOWN to null
                !i.transportUp -> ActiveWorkloadSummary.State.OBSERVING to i.measuredFps
                else -> ActiveWorkloadSummary.State.LOCAL_PROGRESS to i.measuredFps
            }
            ActiveWorkloadSummary.Entry(
                id = i.id,
                profile = i.profile,
                iframeSeconds = EncoderConfig.DEFAULT_IFRAME_SECONDS,
                state = state,
                measuredFps = measuredFps,
                encoderGeneration = if (measuredFps != null) i.encoderGeneration else 0L,
                configKey = if (measuredFps != null) ActiveWorkloadSummary.Entry.configKeyOf(i.profile) else "",
                measuredAtMs = if (measuredFps != null && i.lastMeasuredAtMs >= 0L) i.lastMeasuredAtMs else -1L,
                windowMs = if (measuredFps != null && i.lastMeasuredAtMs >= 0L && i.windowMs > 0L) i.windowMs else 0L,
                failure = if (i.terminal) i.failure else null
            )
        }
}
