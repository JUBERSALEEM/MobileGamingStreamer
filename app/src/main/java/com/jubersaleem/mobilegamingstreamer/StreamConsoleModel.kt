package com.jubersaleem.mobilegamingstreamer

/** Compact labels for the real Stream control panel; unknown is never healthy. */
internal object StreamConsoleModel {
    data class Readout(val label: String, val value: String, val active: Boolean)

    fun readouts(capturePhase: String, captureActive: Boolean, encoderProgress: Boolean,
        networkHealth: String, audioMuted: Boolean): List<Readout> = listOf(
        Readout("Capture", when {
            capturePhase == "RECOVERING" -> "Reconnecting"
            capturePhase == "TEMPORARILY_UNAVAILABLE" || capturePhase == "REAUTHORIZATION_REQUIRED" -> "Interrupted"
            captureActive && capturePhase == "ACTIVE" -> "Sharing"
            else -> "Not confirmed"
        }, captureActive && capturePhase == "ACTIVE"),
        Readout("Encoder", if (encoderProgress) "Output seen" else "Not confirmed", encoderProgress),
        Readout("Local send", when (networkHealth) {
            "HEALTHY" -> "Progressing"
            "DEGRADED" -> "Degraded"
            "STALLED" -> "Stalled"
            "RECOVERING" -> "Reconnecting"
            else -> "Not confirmed"
        }, networkHealth == "HEALTHY"),
        Readout("Audio", if (audioMuted) "Muted" else "Unverified", false)
    )
}
