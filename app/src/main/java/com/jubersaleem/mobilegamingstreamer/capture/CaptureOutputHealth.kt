package com.jubersaleem.mobilegamingstreamer.capture

/** Presentation of shared capture failure independently from RTMP transport.
 * Keep the session and transport states alive for reauthorization; never hide
 * a terminal transport failure or claim a receiver decoded a fresh frame. */
internal object CaptureOutputHealth {
    fun present(output: OutputAggregate.OutputStatus, phase: CapturePhase): OutputAggregate.OutputStatus {
        if (!CaptureSessionPolicy.isInterrupted(phase) || output.state !in setOf(
                OutputAggregate.OutputState.LIVE, OutputAggregate.OutputState.DEGRADED)) return output
        val detail = if (phase == CapturePhase.RECOVERING)
            "Capture reconnecting; fresh producer frame pending. RTMP may still be connected."
        else "Screen capture interrupted; reconnect capture. RTMP may still be connected."
        return output.copy(state = OutputAggregate.OutputState.DEGRADED,
            health = StreamHealth.DEGRADED, detail = detail)
    }
    /** Retain specific denial/cleanup/transport messages while keeping the
     * reconnect action visible on unrelated subsequent status updates. */
    fun message(phase: CapturePhase, alive: Boolean, message: String): String {
        if (!alive || !CaptureSessionPolicy.isInterrupted(phase)) return message
        val marker = if (phase == CapturePhase.RECOVERING) CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE
            else CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE
        val captureMessages = listOf(marker, CaptureSessionPolicy.CAPTURE_INTERRUPTED_MESSAGE,
            CaptureSessionPolicy.CAPTURE_RECOVERING_MESSAGE, CaptureSessionPolicy.CAPTURE_REAUTH_DENIED_MESSAGE,
            CaptureSessionPolicy.CAPTURE_REAUTH_FAILED_MESSAGE)
        return if (captureMessages.any { message.contains(it) }) message else "$marker · $message"
    }

}
