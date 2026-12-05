package com.jubersaleem.mobilegamingstreamer

/** Presentation of local session observations, not receiver or gameplay verification. */
internal data class LiveGuidance(val headline: String, val detail: String)

internal fun liveGuidance(
    capturePhase: String,
    networkHealth: String,
    encoderProgress: Boolean,
    networkAdjustmentEnabled: Boolean,
    previewLimited: Boolean,
    lastBitrateAction: String,
    audioMuted: Boolean
): LiveGuidance {
    val capture = when (capturePhase) {
        "ACTIVE" -> "Screen sharing active"
        "RECOVERING" -> "Reconnecting screen capture"
        "TEMPORARILY_UNAVAILABLE", "REAUTHORIZATION_REQUIRED" -> "Screen capture interrupted"
        else -> "Screen capture not confirmed"
    }
    val delivery = when (networkHealth) {
        "HEALTHY" -> "Local sending progressing"
        "DEGRADED" -> "Local sending degraded"
        "STALLED" -> "Local sending stalled"
        "RECOVERING" -> "Reconnecting destination"
        else -> "Local sending not confirmed"
    }
    val headline = when {
        capturePhase == "RECOVERING" || networkHealth == "RECOVERING" -> "Recovering"
        capturePhase == "TEMPORARILY_UNAVAILABLE" || capturePhase == "REAUTHORIZATION_REQUIRED" ||
            networkHealth == "DEGRADED" || networkHealth == "STALLED" -> "Needs attention"
        previewLimited -> "Reducing preview work"
        networkHealth == "HEALTHY" && capturePhase == "ACTIVE" && encoderProgress -> "Local pipeline responding"
        else -> "Checking the stream"
    }
    val video = if (encoderProgress) "Encoder output observed" else "Encoder output not confirmed"
    val audio = if (audioMuted) "Stream audio muted" else "Audio delivery not verified"
    val adjustment = if (!networkAdjustmentEnabled) "Network bitrate adjustment off"
        else if (lastBitrateAction.isNotBlank()) "Last bitrate action: $lastBitrateAction"
        else "Network bitrate adjustment enabled where the encoder can be safely controlled"
    return LiveGuidance(headline, "$capture · $video\n$delivery · $audio\n$adjustment")
}
