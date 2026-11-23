package com.jubersaleem.mobilegamingstreamer.capture

/**
 * M6 surface-recovery guidance (pure, recommendation-only).
 *
 * Seam analysis (RootEncoder 2.8.1 `StreamBase.changeVideoSource`):
 * the call re-inits the replacement source at the live encoder's
 * size/fps/rotation, stops the old source, and starts the new one on
 * the same GL surface — the encoder, the RTMP socket, and the audio
 * pipeline are untouched. If the replacement fails to start, the
 * library restarts the OLD source and rethrows, so a failed swap
 * degrades to the previous picture rather than a dead stream. The
 * capture-reauthorization path already swaps through this exact seam,
 * and it must keep working unchanged.
 *
 * Even so, no automatic trigger is added: recreating the video source
 * mid-session drops at least a GOP and races the reauth state
 * machine, so the policy below only *recommends* the existing manual
 * Reconnect capture action. The service surfaces the recommendation
 * in telemetry ([StreamTelemetry.surfaceHint]); the user decides.
 *
 * Pure Kotlin with no Android dependencies.
 */
object SurfaceRecoveryPolicy {
    const val GUIDANCE =
        "Encoder is quiet while the session is up — Reconnect capture may restore " +
            "video without stopping the stream."

    /**
     * Recommend a manual surface recreation: the session is up, the
     * encoder produced at least once but has been quiet past the
     * stall window, and no capture interruption/recovery is already
     * handling it.
     */
    fun recommendRecreation(
        sessionActive: Boolean,
        encoderProducedOnce: Boolean,
        encoderQuietPastWindow: Boolean,
        captureInterruptedOrRecovering: Boolean
    ): Boolean {
        return sessionActive &&
            encoderProducedOnce &&
            encoderQuietPastWindow &&
            !captureInterruptedOrRecovering
    }
}
